import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, test, vi } from 'vitest'
import App from './App.tsx'
import { syncRun, syncState } from './mock/fixtures.ts'
import { stubApi } from './mock/stubFetch.ts'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  window.location.hash = ''
})

test('the sidebar shows the version and opens the four views', async () => {
  stubApi()
  const user = userEvent.setup()
  render(<App />)

  expect(await screen.findByText('wersja 1.2.3')).toBeDefined()
  expect(await screen.findByRole('heading', { name: 'Wyzwania' })).toBeDefined()

  await user.click(screen.getByRole('link', { name: 'Dziś i wczoraj' }))
  expect(await screen.findByRole('heading', { name: 'Dziś' })).toBeDefined()

  await user.click(screen.getByRole('link', { name: 'Garmin i synchronizacja' }))
  expect(await screen.findByRole('heading', { name: 'Garmin i synchronizacja' })).toBeDefined()

  await user.click(screen.getByRole('link', { name: 'Wyzwania' }))
  await user.click(await screen.findByRole('link', { name: 'Miesiąc kroków' }))
  expect(await screen.findByRole('heading', { name: 'Historia wyzwania' })).toBeDefined()
  expect(within(screen.getByRole('navigation', { name: 'Widoki' })).getByRole('link', { name: 'Wyzwania' }).getAttribute('aria-current')).toBe('page')
})

test('a banner warns when a new Garmin login is needed', async () => {
  stubApi((path) =>
    path === '/api/sync' ? Response.json(syncState({ loginNeeded: true, garmin: { ...syncState().garmin, state: 'LOGIN_REQUIRED' } })) : undefined,
  )
  render(<App />)

  expect((await screen.findByRole('alert')).textContent).toContain('Wymagane ponowne logowanie do Garmina')
})

test('a banner warns when the data is stale', async () => {
  stubApi((path) => (path === '/api/sync' ? Response.json(syncState({ stale: true })) : undefined))
  render(<App />)

  expect((await screen.findByRole('alert')).textContent).toContain('nieświeże')
})

test('an unreachable backend is reported with a retry button', async () => {
  stubApi(() => new Response(null, { status: 503 }))
  render(<App />)

  expect((await screen.findAllByText(/HTTP 503/)).length).toBeGreaterThan(0)
  expect((await screen.findAllByRole('button', { name: 'Spróbuj ponownie' })).length).toBeGreaterThan(0)
})

test('the banner follows a refresh made in the synchronisation view', async () => {
  let stale = true
  stubApi((path) => (path === '/api/sync' ? Response.json(syncState({ stale })) : undefined))
  const user = userEvent.setup()
  render(<App />)
  expect((await screen.findByRole('alert')).textContent).toContain('nieświeże')

  await user.click(screen.getByRole('link', { name: 'Garmin i synchronizacja' }))
  stale = false
  await user.click(await screen.findByRole('button', { name: 'Odśwież' }))

  await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
})

test('an open page asks every minute and loads the views again after a new synchronisation', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  let runId = 12
  const fetchMock = stubApi((path) =>
    path === '/api/sync' ? Response.json(syncState({ lastSuccessfulRun: { ...syncRun, id: runId } })) : undefined,
  )
  const loads = () => fetchMock.mock.calls.filter(([path]) => path.startsWith('/api/challenges?')).length
  render(<App />)
  await screen.findByRole('link', { name: 'Miesiąc kroków' })
  expect(loads()).toBe(1)

  runId = 13
  await vi.advanceTimersByTimeAsync(60_000)

  await waitFor(() => expect(loads()).toBe(2))
  // what was shown stays while it loads again
  expect(screen.getByRole('link', { name: 'Miesiąc kroków' })).toBeDefined()
  vi.useRealTimers()
})

test('the very first successful synchronisation loads the views again too', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  let synced = false
  const fetchMock = stubApi((path) =>
    path === '/api/sync' ? Response.json(syncState(synced ? {} : { lastSuccessfulRun: null })) : undefined,
  )
  const loads = () => fetchMock.mock.calls.filter(([path]) => path.startsWith('/api/challenges?')).length
  render(<App />)
  await screen.findByRole('link', { name: 'Miesiąc kroków' })

  synced = true
  await vi.advanceTimersByTimeAsync(60_000)

  await waitFor(() => expect(loads()).toBe(2))
  vi.useRealTimers()
})
