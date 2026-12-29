import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, test, vi } from 'vitest'
import { monthOf, warsawToday } from '../format/time.ts'
import { availableChallenges, challenges, dayChanges, syncRun, syncState } from '../mock/fixtures.ts'
import { stubApi } from '../mock/stubFetch.ts'
import { ChallengesView } from './ChallengesView.tsx'
import { DayView } from './DayView.tsx'
import { HistoryView } from './HistoryView.tsx'
import { api } from '../api/client.ts'
import { resultToast } from '../manualSync.ts'
import styles from '../styles.css?raw'
import { useAsync } from '../useAsync.ts'
import { AvailableView } from './AvailableView.tsx'
import { SyncView } from './SyncView.tsx'
import { ToastProvider } from '../components/Toasts.tsx'

function SyncPage() {
  return <SyncView state={useAsync(() => api.syncState(), 'sync')} />
}

const renderSync = () =>
  render(
    <ToastProvider>
      <SyncPage />
    </ToastProvider>,
  )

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
  expect(within(running).getByText(/Zostało .* dziennie/)).toBeDefined()

  const oneTime = screen.getByRole('link', { name: 'Spacer weekendowy' }).closest('li')!
  expect(within(oneTime).getByText(/jednorazowe/)).toBeDefined()
  expect(screen.getByRole('link', { name: 'Bieg na 50 mil' }).closest('li')!.textContent).toContain('jednostka nieznana')
  expect(fetchMock).toHaveBeenCalledWith('/api/challenges?month=2026-12')
})

test('the weekly steps show the place and the way to the podium, not a step goal', async () => {
  stubApi()
  render(<ChallengesView month="2026-12" />)

  const weekly = (await screen.findByRole('link', { name: 'Tygodniowe 40 tys. kroków' })).closest('li')!
  expect(within(weekly).getByText('Poza podium')).toBeDefined()
  expect(weekly.textContent).toMatch(/5\. miejsce · 24.996 kroków/)
  expect(weekly.textContent).toMatch(/3\. miejsce: 28.408 kroków/)
  expect(weekly.textContent).toMatch(/Brakuje 3.412 kroków do podium/)
  expect(weekly.textContent).not.toMatch(/40.000|%/)
})

test('on the podium the weekly steps show the lead and no bar', async () => {
  const onPodium = challenges(warsawToday()).map((challenge) =>
    challenge.standing
      ? { ...challenge, standing: { rank: 2, onPodium: true, rivalSteps: 23_756, gap: 1_240, finalAt: null } }
      : challenge,
  )
  stubApi((path) => (path.startsWith('/api/challenges?') ? Response.json(onPodium) : undefined))
  render(<ChallengesView month="2026-12" />)

  const weekly = (await screen.findByRole('link', { name: 'Tygodniowe 40 tys. kroków' })).closest('li')!
  expect(within(weekly).getByText('Na podium')).toBeDefined()
  expect(weekly.textContent).toMatch(/Przewaga 1.240 kroków nad 4\. miejscem/)
  expect(within(weekly).queryByRole('progressbar')).toBeNull()
})

const endedWeek = (finalAt: string | null) =>
  challenges(warsawToday()).map((challenge) =>
    challenge.standing
      ? {
          ...challenge,
          phase: 'ENDED' as const,
          pace: { ...challenge.pace, daysLeft: 0 },
          standing: { ...challenge.standing, finalAt },
        }
      : challenge,
  )

test('an ended week says its place is not final yet', async () => {
  stubApi((path) => (path.startsWith('/api/challenges?') ? Response.json(endedWeek(null)) : undefined))
  render(<ChallengesView month="2026-12" />)

  const weekly = (await screen.findByRole('link', { name: 'Tygodniowe 40 tys. kroków' })).closest('li')!
  expect(weekly.textContent).toContain('stan z ostatniego odczytu, wynik jeszcze nieostateczny')
  expect(weekly.textContent).toMatch(/Do podium zabrakło 3.412 kroków/)
  expect(weekly.textContent).not.toContain('0 dni')
})

test('a settled week shows its result as final, on the card and in the history', async () => {
  const final = endedWeek('2026-12-21T11:30:00Z')
  stubApi((path) => {
    if (path.startsWith('/api/challenges?')) {
      return Response.json(final)
    }
    return path.endsWith('/history')
      ? Response.json({ challenge: final.find((challenge) => challenge.standing), days: [] })
      : undefined
  })
  render(<ChallengesView month="2026-12" />)
  const weekly = (await screen.findByRole('link', { name: 'Tygodniowe 40 tys. kroków' })).closest('li')!
  expect(weekly.textContent).toContain('wynik końcowy')
  expect(weekly.textContent).not.toContain('nieostateczny')

  cleanup()
  render(<HistoryView id={8} />)
  expect(await screen.findByText('końcowy')).toBeDefined()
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
  expect(exact.textContent).toContain('Razem ')
  expect(exact.className).toContain('row--exact')

  const spans = screen.getByRole('link', { name: 'Czas na spacer' }).closest('li')!
  expect(spans.textContent).toContain('≈ +45 min')
  expect(spans.textContent).toContain('wcześniejszych dni')
  expect(spans.className).toContain('row--estimate')

  const gap = screen.getByRole('link', { name: 'Szlak Appalachów' }).closest('li')!
  expect(gap.textContent).toContain('brak danych')
  expect(gap.textContent).not.toMatch(/\+|\d/)

  const notClosed = screen.getByRole('link', { name: 'Spalanie kalorii' }).closest('li')!
  expect(notClosed.textContent).toContain('co najmniej')
  expect(screen.getByText('Zdobyte')).toBeDefined()
  // a finished challenge is only named as earned, a one-time one has no progress to show
  expect(screen.getAllByRole('link', { name: 'Intensywny miesiąc' })).toHaveLength(1)
  expect(screen.queryByRole('link', { name: 'Spacer weekendowy' })).toBeNull()
})

test('the ring of a past day shows that day, not today', async () => {
  const day = dayChanges('yesterday', warsawToday())
  const entry = day.challenges[0]
  const today = { ...entry.challenge, earned: true, earnedAt: '2999-01-01T10:00:00', percent: 100 }
  const then = { ...entry.progress, progress: (entry.challenge.goal ?? 0) / 4 }
  stubApi((path) =>
    path === '/api/days/yesterday' ? Response.json({ ...day, challenges: [{ challenge: today, progress: then }] }) : undefined,
  )
  render(<DayView day="yesterday" />)

  const tile = (await screen.findByText(/^Razem /)).closest('li')!
  const [filled, whole] = tile.querySelector('.ring__value')!.getAttribute('stroke-dasharray')!.split(' ').map(Number)
  expect(filled / whole).toBeCloseTo(0.25)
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
  expect(screen.getByText('Tego dnia żadne wyzwanie nie czekało na postęp.')).toBeDefined()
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
    forecast: null,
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
  renderSync()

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
  renderSync()

  expect(await screen.findByText('Wymagane ponowne logowanie')).toBeDefined()
  expect(screen.getByText(/Uruchom narzędzie logowania/)).toBeDefined()
  expect(screen.getByText(/Garmin ograniczył liczbę zapytań/)).toBeDefined()
  expect(screen.getByText('Jeszcze nie było.')).toBeDefined()
  expect(screen.getByText(/od ponad 18 godzin/)).toBeDefined()
})

const posting = (answers: Response[]) => (path: string, init?: RequestInit) =>
  path === '/api/sync' && init?.method === 'POST' ? answers.shift() : undefined

async function syncButton() {
  renderSync()
  return screen.findByRole('button', { name: 'Synchronizuj teraz' })
}

const SLOW = { timeout: 4_000 }

test('the button tells that the synchronisation started, then what it brought', async () => {
  const started = { ...syncRun, id: 13, status: 'RUNNING', finishedAt: null }
  let posted = false
  let polls = 0
  stubApi((path, init) => {
    if (path !== '/api/sync') {
      return undefined
    }
    if (init?.method === 'POST') {
      posted = true
      return Response.json(started, { status: 202 })
    }
    if (!posted) {
      return undefined
    }
    polls += 1
    const running = polls < 3
    return Response.json(syncState({ running, lastRun: running ? { ...started, status: 'RUNNING' } : { ...syncRun, id: 13, changed: 2 } }))
  })
  const user = userEvent.setup()
  const button = await syncButton()

  await user.click(button)
  expect(await screen.findByText('Synchronizacja z Garminem ruszyła…')).toBeDefined()
  expect(screen.getByRole('progressbar', { name: 'Trwa' })).toBeDefined()
  expect((screen.getByRole('button', { name: 'Synchronizacja trwa…' }) as HTMLButtonElement).disabled).toBe(true)

  expect(await screen.findByText('Synchronizacja zakończona: zmienił się postęp w 2 wyzwaniach.', {}, SLOW)).toBeDefined()
  expect(screen.queryByText('Synchronizacja z Garminem ruszyła…')).toBeNull()
  expect(screen.queryByRole('progressbar', { name: 'Trwa' })).toBeNull()
})

test.each([
  ['OK', null, 0, 'Synchronizacja zakończona: bez zmian w wyzwaniach.'],
  ['OK', null, 1, 'Synchronizacja zakończona: zmienił się postęp w 1 wyzwaniu.'],
  ['PARTIAL', 'UNAVAILABLE', 1, 'Synchronizacja częściowa: zmienił się postęp w 1 wyzwaniu. Powód:'],
  ['FAILED', 'RATE_LIMITED', null, 'Synchronizacja nieudana: Garmin ograniczył'],
  ['FAILED', null, null, 'Synchronizacja nieudana: brak szczegółów.'],
] as const)('a run that ends %s with %s is reported', (status, errorCode, changed, text) => {
  expect(resultToast({ ...syncRun, status, errorCode, changed }).text).toContain(text)
})

test('a synchronisation that does not end is reported as taking long', () => {
  expect(resultToast(null).tone).toBe('warn')
})

test('409 and 429 are explained in plain words', async () => {
  stubApi(
    posting([
      new Response(null, { status: 409 }),
      new Response(null, { status: 429, headers: { 'Retry-After': '540' } }),
      new Response(null, { status: 429 }),
      new Response(null, { status: 500 }),
    ]),
  )
  const user = userEvent.setup()
  const button = await syncButton()

  await user.click(button)
  const busy = (await screen.findByText(/Synchronizacja już trwa/)).closest('li')!
  // a toast that will go by itself counts down instead of showing a running bar
  expect(busy.querySelector<HTMLElement>('.toast__timer')?.style.animationDuration).toBe('10000ms')
  await user.click(button)
  expect(await screen.findByText(/mniej niż 10 minut temu.*Spróbuj za 9 min/)).toBeDefined()
  await user.click(button)
  expect(await screen.findByText(/Spróbuj za kilka minut/)).toBeDefined()
  await user.click(button)
  expect((await screen.findByRole('alert')).textContent).toContain('HTTP 500')
})

test('the refresh button answers, and a toast can be closed', async () => {
  let fail = false
  stubApi((path) => (path === '/api/sync' && fail ? new Response(null, { status: 503 }) : undefined))
  const user = userEvent.setup()
  renderSync()
  const refresh = await screen.findByRole('button', { name: 'Odśwież' })

  await user.click(refresh)
  expect(await screen.findByText('Stan synchronizacji odświeżony.')).toBeDefined()
  await user.click(screen.getByRole('button', { name: 'Zamknij powiadomienie' }))
  expect(screen.queryByText('Stan synchronizacji odświeżony.')).toBeNull()

  fail = true
  await user.click(refresh)
  expect(await screen.findByText(/Nie udało się odświeżyć stanu \(HTTP 503\)/)).toBeDefined()
  // what was already shown stays
  expect(screen.getByText('Połączono')).toBeDefined()
})

test('the synchronisation view shows the watch upload and a paused refresh', async () => {
  stubApi((path) => (path === '/api/sync' ? Response.json(syncState({ backoffUntil: '2026-12-18T07:00:00Z' })) : undefined))
  renderSync()

  expect(await screen.findByText(/Dane z zegarka z 18 gru, 06:14/)).toBeDefined()
  expect(screen.getByText(/wstrzymane do 18 gru, 08:00/)).toBeDefined()
})

test('an unknown watch upload is said to be unknown', async () => {
  stubApi((path) => (path === '/api/sync' ? Response.json(syncState({ watchUploadedAt: null })) : undefined))
  renderSync()

  expect(await screen.findByText(/nie jest znany/)).toBeDefined()
})

test('the challenges show a tile with the last synchronisation and the watch upload', async () => {
  stubApi()
  render(<ChallengesView month="2026-12" sync={syncState()} />)

  const tile = (await screen.findByRole('link', { name: 'Ostatnia synchronizacja' })).closest('li')!
  expect(tile.textContent).toContain('18 gru, 06:40')
  expect(tile.textContent).toContain('dane z zegarka z 18 gru, 06:14')
  expect(tile.parentElement!.children).toHaveLength(6)
})

test('the tile is honest before the first synchronisation', async () => {
  stubApi()
  render(<ChallengesView month="2026-12" sync={syncState({ lastSuccessfulRun: null, watchUploadedAt: null, stale: true })} />)

  const tile = (await screen.findByRole('link', { name: 'Ostatnia synchronizacja' })).closest('li')!
  expect(tile.textContent).toContain('—')
  expect(tile.textContent).toContain('nieznany')
})

test('the cards are laid out four in a row at most', () => {
  expect(styles).toContain('minmax(min(100%, max(16rem, calc((100% - 2.25rem) / 4))), 1fr)')
})

test('one typical session in reach and nothing made at all get their own wording', async () => {
  stubApi()
  render(<ChallengesView month="2026-12" />)

  const reach = (await screen.findByRole('link', { name: 'Long Run Month' })).closest('li')!
  expect(within(reach).getByText('W zasięgu: wystarczy jeden aktywny dzień')).toBeDefined()

  const untouched = screen.getByRole('link', { name: 'Swim Month' }).closest('li')!
  expect(within(untouched).getByText('Nierealne: brak postępu od początku wyzwania')).toBeDefined()
})

test('the groups come in the order of what can be acted on', async () => {
  stubApi()
  render(<ChallengesView month="2026-12" />)

  await screen.findByRole('link', { name: 'Miesiąc kroków' })
  const titles = screen.getAllByRole('heading', { level: 2 }).map((heading) => heading.firstChild?.textContent)
  expect(titles).toEqual(['Na dobrej drodze', 'Do nadrobienia', 'Pozostałe', 'Nierealne', 'Zaliczone'])
})

test('the button is disabled while a synchronisation runs', async () => {
  stubApi((path) => (path === '/api/sync' ? Response.json(syncState({ running: true })) : undefined))
  renderSync()

  const button = await screen.findByRole('button', { name: 'Synchronizacja trwa…' })
  expect((button as HTMLButtonElement).disabled).toBe(true)
})

test('cards say when the goal is reached, flag the challenges at risk and call lost goals unrealistic', async () => {
  stubApi()
  render(<ChallengesView month="2026-12" />)

  const steps = (await screen.findByRole('link', { name: 'Miesiąc kroków' })).closest('li')!
  expect(within(steps).getByText(/Nierealne: potrzeba .* dziennie, a tyle nie padało/)).toBeDefined()

  const running = screen.getByRole('link', { name: 'Bieganie – etap 4' }).closest('li')!
  expect(within(running).getByText(/Nierealne: potrzeba .* dziennie, a tyle nie padało/)).toBeDefined()

  expect(within(running).getByText('Nierealne', { selector: '.chip' })).toBeDefined()
  expect(within(running).queryByText('Do nadrobienia')).toBeNull()
  expect(within(screen.getByRole('region', { name: 'Nierealne' })).getByRole('link', { name: 'Bieganie – etap 4' })).toBeDefined()

  const walk = screen.getByRole('link', { name: 'Czas na spacer' }).closest('li')!
  expect(within(walk).getByText(/Zagrożone: przy obecnym tempie cel dopiero .*, 4 dni po terminie/)).toBeDefined()

  const calories = screen.getByRole('link', { name: 'Spalanie kalorii' }).closest('li')!
  expect(within(calories).getByText(/Prognoza: cel .*, 3 dni przed końcem/)).toBeDefined()

  const active = screen.getByRole('link', { name: 'Aktywny miesiąc' }).closest('li')!
  expect(within(active).getByText(/w ostatnim dniu \(orientacyjnie\)/)).toBeDefined()

  const mile = screen.getByRole('link', { name: 'Bieg na 50 mil' }).closest('li')!
  expect(within(mile).getByText('Za mało danych na prognozę')).toBeDefined()
})

function AvailablePage() {
  return <AvailableView state={useAsync(() => api.availableChallenges(), 'available')} />
}

const renderAvailable = () =>
  render(
    <ToastProvider>
      <AvailablePage />
    </ToastProvider>,
  )

test('the new challenges are grouped, running ones first, with what waiting costs', async () => {
  stubApi()
  renderAvailable()

  const running = (await screen.findByRole('region', { name: 'Już trwają' })).querySelectorAll('li')
  expect(running).toHaveLength(2)
  expect(within(running[0]).getByText('Bieganie – etap 4')).toBeDefined()
  expect(within(running[0]).getByText(/Trwa od 9 dni · zostało 22 dni/)).toBeDefined()
  expect(within(running[0]).getByText(/Dołączając dziś: .* dziennie \(na starcie: .*\)/)).toBeDefined()
  const upcoming = screen.getByRole('region', { name: 'Startują wkrótce' }).querySelectorAll('li')
  expect(upcoming).toHaveLength(2)
  expect(within(upcoming[0]).getByText('Miesiąc kroków')).toBeDefined()
  expect(within(upcoming[0]).getByText('Start za 12 dni')).toBeDefined()
  expect(within(upcoming[1]).getByText('jednorazowe', { exact: false })).toBeDefined()
  expect(screen.queryByText(/Ukryte/)).toBeNull()
})

test('"not interested" hides the challenge for good and says so', async () => {
  const hidden = new Set<number>()
  const fetchMock = stubApi((path, init) => {
    if (path === '/api/available-challenges/101/hide' && init?.method === 'POST') {
      hidden.add(101)
      return Response.json({})
    }
    if (path === '/api/available-challenges') {
      return Response.json(availableChallenges(warsawToday(), hidden))
    }
    return undefined
  })
  renderAvailable()
  const first = (await screen.findByRole('region', { name: 'Już trwają' })).querySelectorAll('li')[0]

  await userEvent.click(within(first).getByRole('button', { name: 'Nie interesuje mnie' }))

  expect(fetchMock).toHaveBeenCalledWith('/api/available-challenges/101/hide', { method: 'POST' })
  expect(await screen.findByText(/Ukryto „Bieganie – etap 4”. Nie wróci ani w aplikacji, ani w e-mailu./)).toBeDefined()
  expect(await screen.findByText('Ukryte (1)')).toBeDefined()
})

test('a hidden challenge can be restored', async () => {
  const hidden = new Set<number>([101])
  const fetchMock = stubApi((path, init) => {
    if (path === '/api/available-challenges/101/restore' && init?.method === 'POST') {
      hidden.delete(101)
      return Response.json({})
    }
    return path === '/api/available-challenges' ? Response.json(availableChallenges(warsawToday(), hidden)) : undefined
  })
  renderAvailable()

  await userEvent.click(await screen.findByText('Ukryte (1)'))
  await userEvent.click(screen.getByRole('button', { name: 'Przywróć' }))

  expect(fetchMock).toHaveBeenCalledWith('/api/available-challenges/101/restore', { method: 'POST' })
  expect(await screen.findByText('Przywrócono „Bieganie – etap 4”.')).toBeDefined()
  expect(screen.queryByText(/Ukryte/)).toBeNull()
})

test('nothing to join is said plainly', async () => {
  stubApi((path) =>
    path === '/api/available-challenges' ? Response.json(availableChallenges(warsawToday(), new Set(), true)) : undefined,
  )
  renderAvailable()

  expect(await screen.findByText('Brak nowych wyzwań do dołączenia.')).toBeDefined()
})

test('a failing action is told and changes nothing', async () => {
  stubApi((path, init) =>
    path.endsWith('/hide') && init?.method === 'POST' ? new Response(null, { status: 500 }) : undefined,
  )
  renderAvailable()
  const first = (await screen.findByRole('region', { name: 'Już trwają' })).querySelectorAll('li')[0]

  await userEvent.click(within(first).getByRole('button', { name: 'Nie interesuje mnie' }))

  expect(await screen.findByText(/Nie udało się zmienić wyzwania \(HTTP 500\)/)).toBeDefined()
})
