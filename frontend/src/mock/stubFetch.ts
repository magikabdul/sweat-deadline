import { vi } from 'vitest'
import { availableChallenges, badges, dayChanges, history, syncState, challenges } from './fixtures.ts'
import { warsawToday } from '../format/time.ts'

type Handler = (path: string, init?: RequestInit) => Response | undefined

/** Stubs fetch with the synthetic data; `override` answers first, so a test can change one endpoint. */
export function stubApi(override: Handler = () => undefined) {
  const today = warsawToday()
  const fetchMock = vi.fn((path: string, init?: RequestInit) => {
    const custom = override(path, init)
    if (custom) {
      return Promise.resolve(custom)
    }
    const historyId = /^\/api\/challenges\/(\d+)\/history$/.exec(path)
    const day = /^\/api\/days\/(.+)$/.exec(path)
    switch (true) {
      case path === '/api/status':
        return Promise.resolve(Response.json({ application: 'sweat-deadline', version: '1.2.3' }))
      case path.startsWith('/api/challenges?month='):
        return Promise.resolve(Response.json(challenges(today)))
      case historyId !== null:
        return Promise.resolve(Response.json(history(Number(historyId[1]), today)))
      case day !== null:
        return Promise.resolve(Response.json(dayChanges(day[1], today)))
      case path === '/api/available-challenges':
        return Promise.resolve(Response.json(availableChallenges(today)))
      case path === '/api/badges':
        return Promise.resolve(Response.json(badges(today)))
      case path === '/api/sync':
        return Promise.resolve(Response.json(syncState()))
      default:
        return Promise.resolve(new Response(null, { status: 404 }))
    }
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}
