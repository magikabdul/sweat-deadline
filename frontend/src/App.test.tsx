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

test('the menu counts the challenges waiting to be joined and opens them', async () => {
  stubApi()
  const user = userEvent.setup()
  render(<App />)

  const link = await screen.findByRole('link', { name: /Nowe wyzwania/ })
  await waitFor(() => expect(within(link).getByText('4')).toBeDefined())

  await user.click(link)
  expect(await screen.findByRole('heading', { name: 'Nowe wyzwania' })).toBeDefined()
})

test('the menu opens the streaks and badges', async () => {
  stubApi()
  const user = userEvent.setup()
  render(<App />)

  await user.click(await screen.findByRole('link', { name: 'Serie i odznaki' }))

  expect(await screen.findByRole('heading', { name: 'Serie i odznaki' })).toBeDefined()
  expect(await screen.findByRole('region', { name: 'Do wyboru' })).toBeDefined()
})

test('a banner warns when a new Garmin login is needed', async () => {
  stubApi((path) =>
    path === '/api/sync' ? Response.json(syncState({
          loginNeeded: true,
          garmin: { ...syncState().garmin, state: 'LOGIN_REQUIRED' },
          problems: [{ source: null, problem: 'LOGIN', code: null, lastGoodRead: '2026-12-17T20:40:00Z' }],
        })) : undefined,
  )
  render(<App />)

  expect((await screen.findByRole('alert')).textContent).toContain('Garmin wymaga ponownego logowania')
})

test('a banner tells apart a refusal and a changed answer, and names the last good read', async () => {
  stubApi((path) =>
    path === '/api/sync'
      ? Response.json(
          syncState({
            problems: [
              { source: 'VIRTUAL', problem: 'REFUSED', code: 'FORBIDDEN', lastGoodRead: '2026-12-17T20:40:00Z' },
              { source: 'AD_HOC', problem: 'CHANGED', code: 'BAD_RESPONSE', lastGoodRead: null },
            ],
          }),
        )
      : undefined,
  )
  render(<App />)

  const alerts = await screen.findAllByRole('alert')
  expect(alerts).toHaveLength(2)
  expect(alerts[0].textContent).toContain('nie odpowiada na zapytania o wyzwania wirtualne')
  expect(alerts[0].textContent).toContain('ostatni dobry odczyt')
  expect(alerts[0].className).toContain('banner--warn')
  expect(alerts[1].textContent).toContain('zmienił odpowiedź dla: tygodniowe wyzwanie krokowe')
  expect(alerts[1].textContent).toContain('poprawka kodu')
  expect(alerts[1].className).toContain('banner--bad')
})

test('a failing watch check shows a calm banner that says the refresh is only hourly', async () => {
  stubApi((path) =>
    path === '/api/sync'
      ? Response.json(
          syncState({
            problems: [{ source: 'WATCH', problem: 'REFUSED', code: 'UNAVAILABLE', lastGoodRead: '2026-12-17T20:40:00Z' }],
          }),
        )
      : undefined,
  )
  render(<App />)

  const alert = await screen.findByRole('alert')
  expect(alert.textContent).toContain('Nie można sprawdzić, kiedy zegarek wysłał dane')
  expect(alert.textContent).toContain('raz na godzinę')
  expect(alert.className).toContain('banner--info')
})

test('a rate limited watch check says the automatic refresh is paused', async () => {
  stubApi((path) =>
    path === '/api/sync'
      ? Response.json(
          syncState({
            backoffUntil: '2026-12-17T21:40:00Z',
            syncBackoffUntil: '2026-12-17T21:40:00Z',
            problems: [{ source: 'WATCH', problem: 'REFUSED', code: 'RATE_LIMITED', lastGoodRead: null }],
          }),
        )
      : undefined,
  )
  render(<App />)

  const alert = await screen.findByRole('alert')
  expect(alert.textContent).toContain('automatyczne odświeżanie postępu jest wstrzymane do')
  expect(alert.textContent).not.toContain('raz na godzinę')
})

test('a rate limited watch check while the synchronisations still run says the refresh is hourly', async () => {
  stubApi((path) =>
    path === '/api/sync'
      ? Response.json(
          syncState({
            backoffUntil: '2026-12-17T21:40:00Z',
            syncBackoffUntil: null,
            problems: [{ source: 'WATCH', problem: 'REFUSED', code: 'RATE_LIMITED', lastGoodRead: null }],
          }),
        )
      : undefined,
  )
  render(<App />)

  const alert = await screen.findByRole('alert')
  expect(alert.textContent).toContain('raz na godzinę')
  expect(alert.textContent).not.toContain('wstrzymane')
})

test('stale data is still reported beside a watch check problem', async () => {
  stubApi((path) =>
    path === '/api/sync'
      ? Response.json(
          syncState({
            stale: true,
            problems: [{ source: 'WATCH', problem: 'CHANGED', code: 'BAD_RESPONSE', lastGoodRead: null }],
          }),
        )
      : undefined,
  )
  render(<App />)

  const alerts = await screen.findAllByRole('alert')
  expect(alerts).toHaveLength(2)
  expect(alerts[1].textContent).toContain('nieświeże')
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

test('an open page asks every minute and loads the views again, once', async () => {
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

function show(visibility: DocumentVisibilityState) {
  vi.spyOn(document, 'visibilityState', 'get').mockReturnValue(visibility)
  document.dispatchEvent(new Event('visibilitychange'))
}

const challengeLoads = (fetchMock: ReturnType<typeof stubApi>) =>
  fetchMock.mock.calls.filter(([path]) => path.startsWith('/api/challenges?')).length

test('a visible page loads its data every minute, a hidden one not at all', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  const fetchMock = stubApi()
  render(<App />)
  await screen.findByRole('link', { name: 'Miesiąc kroków' })

  await vi.advanceTimersByTimeAsync(60_000)
  await waitFor(() => expect(challengeLoads(fetchMock)).toBe(2))

  show('hidden')
  const calls = fetchMock.mock.calls.length
  await vi.advanceTimersByTimeAsync(180_000)
  expect(fetchMock.mock.calls).toHaveLength(calls)

  // back to the tab: at once, and only once although the focus event comes too
  show('visible')
  window.dispatchEvent(new Event('focus'))
  await waitFor(() => expect(challengeLoads(fetchMock)).toBe(3))
  await vi.advanceTimersByTimeAsync(100)
  expect(challengeLoads(fetchMock)).toBe(3)
  vi.restoreAllMocks()
  vi.useRealTimers()
})

test('a failed background reload keeps the data on screen', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  let broken = false
  const fetchMock = stubApi((path) =>
    broken && path.startsWith('/api/challenges?') ? new Response(null, { status: 503 }) : undefined,
  )
  render(<App />)
  await screen.findByRole('link', { name: 'Miesiąc kroków' })

  broken = true
  await vi.advanceTimersByTimeAsync(60_000)

  await waitFor(() => expect(challengeLoads(fetchMock)).toBe(2))
  await vi.advanceTimersByTimeAsync(100)
  expect(screen.getByRole('link', { name: 'Miesiąc kroków' })).toBeDefined()
  expect(screen.queryByText(/HTTP 503|Wczytuję/)).toBeNull()
  vi.useRealTimers()
})

test('a failing badge read shows a calm banner of its own', async () => {
  stubApi((path) =>
    path === '/api/sync'
      ? Response.json(
          syncState({
            problems: [{ source: 'BADGE_PROGRESS', problem: 'REFUSED', code: 'FORBIDDEN', lastGoodRead: '2026-12-17T20:40:00Z' }],
          }),
        )
      : undefined,
  )
  render(<App />)

  const alert = await screen.findByRole('alert')
  expect(alert.textContent).toContain('serie i odznaki')
  expect(alert.className).toContain('banner--info')
})
