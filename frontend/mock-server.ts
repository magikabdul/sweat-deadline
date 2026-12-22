import type { Plugin } from 'vite'
import { warsawToday } from './src/format/time.ts'
import type { SourceProblem } from './src/api/types.ts'
import { availableChallenges, badges, challenges, dayChanges, history, syncRun, syncState } from './src/mock/fixtures.ts'

const SYNC_ANSWERS = [202, 409, 429] as const
const SYNC_DURATION_MS = 5_000
const MINUTE_MS = 60_000

const LAST_GOOD_READ = new Date(Date.now() - 30 * 60 * MINUTE_MS).toISOString()
const MOCK_PROBLEMS: Record<string, SourceProblem[]> = {
  login: [{ source: null, problem: 'LOGIN', code: null, lastGoodRead: LAST_GOOD_READ }],
  refused: [{ source: 'VIRTUAL', problem: 'REFUSED', code: 'FORBIDDEN', lastGoodRead: LAST_GOOD_READ }],
  watch: [{ source: 'WATCH', problem: 'REFUSED', code: 'UNAVAILABLE', lastGoodRead: LAST_GOOD_READ }],
  'watch-limited': [{ source: 'WATCH', problem: 'REFUSED', code: 'RATE_LIMITED', lastGoodRead: LAST_GOOD_READ }],
  changed: [{ source: 'BADGE', problem: 'CHANGED', code: 'BAD_RESPONSE', lastGoodRead: LAST_GOOD_READ }],
  many: [
    { source: 'VIRTUAL', problem: 'REFUSED', code: 'FORBIDDEN', lastGoodRead: LAST_GOOD_READ },
    { source: 'AD_HOC', problem: 'CHANGED', code: 'BAD_RESPONSE', lastGoodRead: null },
  ],
}

/** `MOCK_PROBLEM=watch-limited`: Garmin limits the requests, so the synchronisations are paused too. */
function mockPause(startedAt: number) {
  const until = process.env.MOCK_PROBLEM === 'watch-limited' ? new Date(startedAt + 90 * MINUTE_MS).toISOString() : null
  return { backoffUntil: until, syncBackoffUntil: until }
}

/** Follows, unfollows, hides or restores a badge the way the backend does: following undoes hiding, hiding unfollows. */
function changeBadge(id: number, action: string, tracked: Set<number>, hidden: Set<number>) {
  switch (action) {
    case 'track':
      hidden.delete(id)
      tracked.add(id)
      break
    case 'hide':
      tracked.delete(id)
      hidden.add(id)
      break
    case 'untrack':
      tracked.delete(id)
      break
    default:
      hidden.delete(id)
  }
}

/** Dev-only API: `npm run dev:mock` serves synthetic data on /api, so the UI can be built without the backend. */
export function mockApi(): Plugin {
  let posts = 0
  const hidden = new Set<number>()
  const trackedBadges = new Set<number>()
  const hiddenBadges = new Set<number>()
  let runId = syncRun.id
  let startedAt = Date.now() - 12 * MINUTE_MS
  let finishesAt = startedAt
  const state = () => {
    const running = Date.now() < finishesAt
    const run = {
      ...syncRun,
      id: runId,
      trigger: runId === syncRun.id ? ('AUTOMATIC' as const) : ('MANUAL' as const),
      startedAt: new Date(startedAt).toISOString(),
      finishedAt: running ? null : new Date(finishesAt).toISOString(),
      status: running ? ('RUNNING' as const) : ('OK' as const),
    }
    return syncState({
      problems: MOCK_PROBLEMS[process.env.MOCK_PROBLEM ?? ''] ?? [],
      ...mockPause(startedAt),
      running,
      lastRun: run,
      lastSuccessfulRun: running ? syncRun : run,
      watchUploadedAt: new Date(startedAt - 3 * MINUTE_MS).toISOString(),
    })
  }
  return {
    name: 'sweat-deadline-mock-api',
    configureServer(server) {
      server.middlewares.use('/api', (request, response, next) => {
        const url = new URL(request.url ?? '/', 'http://localhost')
        const today = warsawToday()
        const send = (status: number, body: unknown, headers: Record<string, string> = {}) => {
          response.writeHead(status, { 'Content-Type': 'application/json', ...headers })
          response.end(JSON.stringify(body))
        }
        const historyMatch = /^\/challenges\/(\d+)\/history$/.exec(url.pathname)
        const availableAction = /^\/available-challenges\/(\d+)\/(hide|restore)$/.exec(url.pathname)
        const badgeAction = /^\/badges\/(\d+)\/(track|untrack|hide|restore)$/.exec(url.pathname)
        const dayMatch = /^\/days\/([\w-]+)$/.exec(url.pathname)
        switch (true) {
          case url.pathname === '/status':
            return send(200, { application: 'sweat-deadline', version: 'dev-mock' })
          case url.pathname === '/challenges':
            return send(200, challenges(today))
          case historyMatch !== null:
            return send(200, history(Number(historyMatch[1]), today))
          case dayMatch !== null:
            return send(200, dayChanges(dayMatch[1], today))
          case url.pathname === '/available-challenges':
            return send(200, availableChallenges(today, hidden, process.env.MOCK_AVAILABLE === 'empty'))
          case availableAction !== null && request.method === 'POST': {
            const id = Number(availableAction?.[1])
            if (availableAction?.[2] === 'hide') {
              hidden.add(id)
            } else {
              hidden.delete(id)
            }
            return send(200, {})
          }
          case url.pathname === '/badges':
            return send(200, badges(today, trackedBadges, hiddenBadges, process.env.MOCK_BADGES === 'empty'))
          case badgeAction !== null && request.method === 'POST': {
            const id = Number(badgeAction?.[1])
            changeBadge(id, badgeAction?.[2] ?? '', trackedBadges, hiddenBadges)
            return send(200, {})
          }
          case url.pathname === '/sync' && request.method === 'POST': {
            const answer = SYNC_ANSWERS[posts++ % SYNC_ANSWERS.length]
            if (answer !== 202) {
              return send(answer, { title: 'rejected' }, answer === 429 ? { 'Retry-After': '540' } : {})
            }
            runId += 1
            startedAt = Date.now()
            finishesAt = startedAt + SYNC_DURATION_MS
            return send(202, state().lastRun)
          }
          case url.pathname === '/sync':
            return send(200, state())
          default:
            return next()
        }
      })
    },
  }
}
