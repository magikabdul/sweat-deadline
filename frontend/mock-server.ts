import type { Plugin } from 'vite'
import { warsawToday } from './src/format/time.ts'
import { challenges, dayChanges, history, syncRun, syncState } from './src/mock/fixtures.ts'

const SYNC_ANSWERS = [202, 409, 429] as const

/** Dev-only API: `npm run dev:mock` serves synthetic data on /api, so the UI can be built without the backend. */
export function mockApi(): Plugin {
  let posts = 0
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
          case url.pathname === '/sync' && request.method === 'POST': {
            const answer = SYNC_ANSWERS[posts++ % SYNC_ANSWERS.length]
            return answer === 202
              ? send(202, { ...syncRun, status: 'RUNNING', trigger: 'MANUAL', finishedAt: null })
              : send(answer, { title: 'rejected' }, answer === 429 ? { 'Retry-After': '540' } : {})
          }
          case url.pathname === '/sync':
            return send(200, syncState())
          default:
            return next()
        }
      })
    },
  }
}
