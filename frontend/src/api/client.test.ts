import { afterEach, expect, test, vi } from 'vitest'
import { api, ApiError, parseRetryAfter, startSync } from './client.ts'

afterEach(() => vi.unstubAllGlobals())

test('starting a synchronisation maps 202, 409 and 429', async () => {
  const fetchMock = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ id: 3 }, { status: 202 }))
    .mockResolvedValueOnce(new Response(null, { status: 409 }))
    .mockResolvedValueOnce(new Response(null, { status: 429, headers: { 'Retry-After': '540' } }))
    .mockResolvedValueOnce(new Response(null, { status: 429 }))
  vi.stubGlobal('fetch', fetchMock)

  expect(await startSync()).toEqual({ kind: 'STARTED', run: { id: 3 } })
  expect(await startSync()).toEqual({ kind: 'RUNNING' })
  expect(await startSync()).toEqual({ kind: 'TOO_SOON', retryAfterSeconds: 540 })
  expect(await startSync()).toEqual({ kind: 'TOO_SOON', retryAfterSeconds: null })
  expect(fetchMock).toHaveBeenCalledWith('/api/sync', { method: 'POST' })
})

test('any other answer to the synchronisation request is an error', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 500 })))
  await expect(startSync()).rejects.toBeInstanceOf(ApiError)
})

test('Retry-After is read as seconds or ignored', () => {
  expect(parseRetryAfter('60')).toBe(60)
  expect(parseRetryAfter(null)).toBeNull()
  expect(parseRetryAfter('')).toBeNull()
  expect(parseRetryAfter('Wed, 21 Oct 2026 07:28:00 GMT')).toBeNull()
})

test('reads go to the documented paths and fail on an HTTP error', async () => {
  const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(Response.json([])))
  vi.stubGlobal('fetch', fetchMock)
  await api.challenges('2026-12')
  await api.history(4)
  await api.day('today')
  await api.syncState()
  await api.status()
  await api.availableChallenges()
  expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
    '/api/challenges?month=2026-12',
    '/api/challenges/4/history',
    '/api/days/today',
    '/api/sync',
    '/api/status',
    '/api/available-challenges',
  ])
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 404 })))
  await expect(api.history(9)).rejects.toMatchObject({ status: 404 })
})
