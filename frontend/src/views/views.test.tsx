import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, test, vi } from 'vitest'
import { monthOf, warsawToday } from '../format/time.ts'
import { syncRun, syncState } from '../mock/fixtures.ts'
import { stubApi } from '../mock/stubFetch.ts'
import { ChallengesView } from './ChallengesView.tsx'
import { DayView } from './DayView.tsx'
import { HistoryView } from './HistoryView.tsx'
import { api } from '../api/client.ts'
import { useAsync } from '../useAsync.ts'
import { SyncView } from './SyncView.tsx'

function SyncPage() {
  return <SyncView state={useAsync(() => api.syncState(), 'sync')} />
}

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

test('challenges are listed with readable units and a pace chip', async () => {
  const fetchMock = stubApi()
  render(<ChallengesView month="2026-12" />)

  const calories = (await screen.findByRole('link', { name: 'Spalanie kalorii' })).closest('li')!
  expect(within(calories).getByText(/kcal z 8.000 kcal/)).toBeDefined()
  expect(within(calories).getByText('Na dobrej drodze')).toBeDefined()

  const intense = (await screen.findByRole('link', { name: 'Intensywny miesiąc' })).closest('li')!
  expect(within(intense).getByText(/2 z 2/)).toBeDefined()
  expect(within(intense).getByText('Zaliczone')).toBeDefined()

  const running = screen.getByRole('link', { name: 'Bieganie – etap 4' }).closest('li')!
  expect(within(running).getByText(/52,7 km z 300 km/)).toBeDefined()
  expect(within(running).getByText(/dziennie/)).toBeDefined()

  const oneTime = screen.getByRole('link', { name: 'Spacer weekendowy' }).closest('li')!
  expect(within(oneTime).getByText(/jednorazowe/)).toBeDefined()
  expect(screen.getByRole('link', { name: 'Bieg na 50 mil' }).closest('li')!.textContent).toContain('jednostka nieznana')
  expect(fetchMock).toHaveBeenCalledWith('/api/challenges?month=2026-12')
})

test('the month picker links to the neighbouring months and defaults to this month', async () => {
  const fetchMock = stubApi()
  render(<ChallengesView month={null} />)

  expect(fetchMock).toHaveBeenCalledWith(`/api/challenges?month=${monthOf(warsawToday())}`)
  const previous = await screen.findByRole('link', { name: 'Poprzedni miesiąc' })
  expect(previous.getAttribute('href')).toMatch(/^#\/miesiac\/\d{4}-\d{2}$/)
  expect(screen.getByRole('link', { name: 'Następny miesiąc' }).getAttribute('href')).toMatch(/^#\/miesiac\//)
})

test('an empty month says so', async () => {
  stubApi((path) => (path.startsWith('/api/challenges?') ? Response.json([]) : undefined))
  render(<ChallengesView month="2025-01" />)

  expect(await screen.findByText('Brak wyzwań w tym miesiącu.')).toBeDefined()
})

test('a day shows exact numbers plainly and estimates or gaps as such', async () => {
  stubApi()
  render(<DayView day="yesterday" />)

  const exact = (await screen.findByRole('link', { name: 'Aktywny miesiąc' })).closest('li')!
  expect(exact.textContent).toContain('+1 aktywność')
  expect(exact.className).toContain('row--exact')

  const spans = screen.getByRole('link', { name: 'Czas na spacer' }).closest('li')!
  expect(spans.textContent).toContain('≈ +45 min')
  expect(spans.textContent).toContain('wcześniejszych dni')
  expect(spans.className).toContain('row--estimate')

  const gap = screen.getByRole('link', { name: 'Zrównoważone HRV' }).closest('li')!
  expect(gap.textContent).toContain('brak danych')
  expect(gap.textContent).not.toMatch(/\+|\d/)

  const notClosed = screen.getByRole('link', { name: 'Spalanie kalorii' }).closest('li')!
  expect(notClosed.textContent).toContain('co najmniej')
  expect(screen.getByText('Zdobyte')).toBeDefined()
})

test('today is marked as still running and failed synchronisations are flagged', async () => {
  stubApi()
  render(<DayView day="today" />)
  expect((await screen.findAllByText(/do tej pory/)).length).toBeGreaterThan(0)
  expect(screen.queryByText(/Nie wszystkie synchronizacje/)).toBeNull()
  cleanup()

  stubApi((path) => {
    if (path !== '/api/days/yesterday') {
      return undefined
    }
    return Response.json({
      date: '2026-12-17',
      challenges: [],
      joined: [],
      earned: [],
      ended: [],
      syncRuns: [{ ...syncRun, status: 'FAILED', errorCode: 'FORBIDDEN' }],
    })
  })
  render(<DayView day="yesterday" />)
  expect(await screen.findByText(/Nie wszystkie synchronizacje/)).toBeDefined()
  expect(screen.getByText('Tego dnia nie trwało żadne wyzwanie.')).toBeDefined()
  expect(screen.getByText(/nieudana \(FORBIDDEN\)/)).toBeDefined()
})

test('a day without synchronisations says so', async () => {
  stubApi((path) =>
    path === '/api/days/yesterday'
      ? Response.json({ date: '2026-12-17', challenges: [], joined: [], earned: [], ended: [], syncRuns: [] })
      : undefined,
  )
  render(<DayView day="yesterday" />)
  expect(await screen.findByText('Brak synchronizacji.')).toBeDefined()
})

test('the history of a challenge has a chart and a table with data quality', async () => {
  stubApi()
  render(<HistoryView id={2} />)

  expect(await screen.findByText('Miesiąc kroków')).toBeDefined()
  expect(screen.getByRole('img', { name: /Wykres/ })).toBeDefined()
  const rows = within(screen.getByRole('table')).getAllByRole('row')
  expect(rows).toHaveLength(10)
  expect(screen.getAllByText('brak danych').length).toBeGreaterThan(0)
  expect(screen.getByText('dzień niedomknięty')).toBeDefined()
  expect(screen.getAllByText(/cel 300.000 kroków/).length).toBeGreaterThan(0)
})

test('a challenge without readings says so instead of drawing a chart', async () => {
  stubApi((path) => {
    if (!path.endsWith('/history')) {
      return undefined
    }
    return Response.json({ challenge: { ...syncChallenge(), startDate: null, endDate: null, goal: null }, days: [] })
  })
  render(<HistoryView id={2} />)
  expect(await screen.findByText('Jeszcze nie ma żadnego odczytu tego wyzwania.')).toBeDefined()
  expect(screen.getByText('Wyzwanie bez dat')).toBeDefined()
})

function syncChallenge() {
  return {
    id: 2,
    name: 'Quiet',
    unit: 'STEPS',
    unitId: 5,
    progress: null,
    pace: { status: 'UPCOMING' },
  }
}

test('the chart breaks the line at a day without a reading instead of bridging it', async () => {
  stubApi()
  render(<HistoryView id={2} />)
  const chart = await screen.findByRole('img', { name: /Wykres/ })
  // the fixture has one NO_DATA day in the middle: two runs of readings, each with a line and an area
  expect(chart.querySelectorAll('path.chart__line')).toHaveLength(2)
  expect(chart.querySelectorAll('path.chart__area')).toHaveLength(2)
})

test('the chart leaves a gap for a day without a reading and a lone day is just a dot', async () => {
  stubApi((path) => {
    if (!path.endsWith('/history')) {
      return undefined
    }
    const day = { baseDate: null, baseAt: null, endAt: null, closed: true, includesEarlierDays: false, fullDay: true }
    return Response.json({
      challenge: { ...syncChallenge(), goal: 100, progress: 10 },
      days: [{ ...day, date: '2026-12-18', progress: 10, delta: 10, quality: 'FROM_START' }],
    })
  })
  render(<HistoryView id={2} />)
  const chart = await screen.findByRole('img', { name: /Wykres/ })
  expect(chart.querySelectorAll('circle')).toHaveLength(1)
  expect(chart.querySelector('path')).toBeNull()
})

test('the synchronisation view shows the Garmin connection and both runs', async () => {
  stubApi()
  render(<SyncPage />)

  expect(await screen.findByText('Połączono')).toBeDefined()
  expect(screen.getByText('Ostatnia synchronizacja')).toBeDefined()
  expect(screen.getByText('Ostatnia udana (wyzwania Garmin)')).toBeDefined()
  expect(screen.getAllByText(/31 wyzwań, 28 odczytów/)).toHaveLength(2)
})

test('a failed run, a missing run and a login request are explained', async () => {
  stubApi((path) =>
    path === '/api/sync'
      ? Response.json(
          syncState({
            loginNeeded: true,
            stale: true,
            garmin: { ...syncState().garmin, state: 'LOGIN_REQUIRED', reason: 'Uruchom narzędzie logowania.' },
            lastRun: { ...syncRun, status: 'FAILED', errorCode: 'RATE_LIMITED', challenges: null, badgeStatus: null },
            lastSuccessfulRun: null,
          }),
        )
      : undefined,
  )
  render(<SyncPage />)

  expect(await screen.findByText('Wymagane ponowne logowanie')).toBeDefined()
  expect(screen.getByText(/Uruchom narzędzie logowania/)).toBeDefined()
  expect(screen.getByText(/Garmin ograniczył liczbę zapytań/)).toBeDefined()
  expect(screen.getByText('Jeszcze nie było.')).toBeDefined()
  expect(screen.getByText(/od ponad 18 godzin/)).toBeDefined()
})

test('the button starts a synchronisation and handles 202, 409 and 429 with Retry-After', async () => {
  const answers = [
    Response.json(syncRun, { status: 202 }),
    new Response(null, { status: 409 }),
    new Response(null, { status: 429, headers: { 'Retry-After': '540' } }),
  ]
  const fetchMock = stubApi((path, init) => (path === '/api/sync' && init?.method === 'POST' ? answers.shift() : undefined))
  const user = userEvent.setup()
  render(<SyncPage />)
  const button = await screen.findByRole('button', { name: 'Synchronizuj teraz' })

  await user.click(button)
  expect((await screen.findByRole('status')).textContent).toContain('ruszyła w tle')

  await user.click(button)
  await waitFor(() => expect(screen.getByRole('status').textContent).toContain('już trwa'))

  await user.click(button)
  await waitFor(() => expect(screen.getByRole('status').textContent).toContain('spróbuj za 9 min'))
  expect(fetchMock.mock.calls.filter(([, init]) => init?.method === 'POST')).toHaveLength(3)
})

test('429 without Retry-After and a server error are reported too', async () => {
  const answers = [new Response(null, { status: 429 }), new Response(null, { status: 500 })]
  stubApi((path, init) => (path === '/api/sync' && init?.method === 'POST' ? answers.shift() : undefined))
  const user = userEvent.setup()
  render(<SyncPage />)
  const button = await screen.findByRole('button', { name: 'Synchronizuj teraz' })

  await user.click(button)
  await waitFor(() => expect(screen.getByRole('status').textContent).toContain('spróbuj za kilka minut'))
  await user.click(button)
  await waitFor(() => expect(screen.getByRole('status').textContent).toContain('HTTP 500'))
})

test('the button is disabled while a synchronisation runs', async () => {
  stubApi((path) => (path === '/api/sync' ? Response.json(syncState({ running: true })) : undefined))
  render(<SyncPage />)

  const button = await screen.findByRole('button', { name: 'Synchronizacja trwa…' })
  expect((button as HTMLButtonElement).disabled).toBe(true)
})
