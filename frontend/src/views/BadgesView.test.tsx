import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, test, vi } from 'vitest'
import { ToastProvider } from '../components/Toasts.tsx'
import { warsawToday } from '../format/time.ts'
import { badges } from '../mock/fixtures.ts'
import { stubApi } from '../mock/stubFetch.ts'
import { BadgesView } from './BadgesView.tsx'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const renderBadges = () =>
  render(
    <ToastProvider>
      <BadgesView />
    </ToastProvider>,
  )

test('the badges to choose from are grouped by category, the closest to the target first', async () => {
  stubApi()
  renderBadges()

  const choices = await screen.findByRole('region', { name: 'Do wyboru' })
  const cards = choices.querySelectorAll('li')
  expect(cards).toHaveLength(4)
  expect(within(choices).getByRole('heading', { name: /Zdrowie i sen/ })).toBeDefined()
  expect(within(choices).getByText('12 dni z 30 dni (40%)')).toBeDefined()
  expect(within(choices).getByText('40 aktywności z 100 aktywności (40%)')).toBeDefined()
  expect(screen.queryByRole('region', { name: 'Śledzone' })).toBeNull()
})

test('an earned badge without a known progress says so and how often it was earned', async () => {
  stubApi()
  renderBadges()

  const nights = (await screen.findByText('Thirty Good Nights')).closest('li')!
  expect(within(nights).getByText('Cel: 30 dni')).toBeDefined()
  expect(within(nights).getByText(/zdobyta 2 razy · powtarzalna · postęp pojawi się po śledzeniu/)).toBeDefined()
  expect(nights.querySelector('progress')).toBeNull()
})

test('following a badge moves it to the followed ones and says so', async () => {
  const tracked = new Set<number>()
  const fetchMock = stubApi((path, init) => {
    if (path === '/api/badges/201/track' && init?.method === 'POST') {
      tracked.add(201)
      return Response.json({})
    }
    return path === '/api/badges' ? Response.json(badges(warsawToday(), tracked)) : undefined
  })
  renderBadges()
  const walking = (await screen.findByText('Thirty Days Walking')).closest('li')!

  await userEvent.click(within(walking).getByRole('button', { name: 'Śledź' }))

  expect(fetchMock).toHaveBeenCalledWith('/api/badges/201/track', { method: 'POST' })
  expect(await screen.findByText('Śledzisz: „Thirty Days Walking”.')).toBeDefined()
  const followed = await screen.findByRole('region', { name: 'Śledzone' })
  expect(within(followed).getByText('Thirty Days Walking')).toBeDefined()
  expect(within(followed).getByRole('progressbar', { name: 'Postęp: Thirty Days Walking' })).toBeDefined()
  expect(within(followed).getByRole('button', { name: 'Przestań śledzić' })).toBeDefined()
})

test('"not interested" hides a badge for good and it can be restored', async () => {
  const hidden = new Set<number>()
  const fetchMock = stubApi((path, init) => {
    if (init?.method === 'POST' && path === '/api/badges/202/hide') {
      hidden.add(202)
      return Response.json({})
    }
    if (init?.method === 'POST' && path === '/api/badges/202/restore') {
      hidden.delete(202)
      return Response.json({})
    }
    return path === '/api/badges' ? Response.json(badges(warsawToday(), new Set(), hidden)) : undefined
  })
  renderBadges()
  const yoga = (await screen.findByText('Hundred Yoga Sessions')).closest('li')!

  await userEvent.click(within(yoga).getByRole('button', { name: 'Nie interesuje mnie' }))

  expect(fetchMock).toHaveBeenCalledWith('/api/badges/202/hide', { method: 'POST' })
  const list = (await screen.findByText(/Ukryte \(1\)/)).closest('details')!
  await userEvent.click(within(list).getByRole('button', { name: 'Przywróć' }))
  expect(fetchMock).toHaveBeenCalledWith('/api/badges/202/restore', { method: 'POST' })
  expect(await screen.findByText('Przywrócono: „Hundred Yoga Sessions”.')).toBeDefined()
})

test('without badges the view says there is nothing to show', async () => {
  stubApi((path) => (path === '/api/badges' ? Response.json(badges(warsawToday(), new Set(), new Set(), true)) : undefined))
  renderBadges()

  expect(await screen.findByText('Brak serii i odznak do pokazania.')).toBeDefined()
})

test('a failing action is told and changes nothing', async () => {
  stubApi((path, init) => (path.endsWith('/track') && init?.method === 'POST' ? new Response(null, { status: 500 }) : undefined))
  renderBadges()
  const walking = (await screen.findByText('Thirty Days Walking')).closest('li')!

  await userEvent.click(within(walking).getByRole('button', { name: 'Śledź' }))

  expect(await screen.findByText(/Nie udało się zmienić odznaki \(HTTP 500\)/)).toBeDefined()
})
