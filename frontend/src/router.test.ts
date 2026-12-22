import { expect, test } from 'vitest'
import { links, parseRoute } from './router.ts'

test('hashes map to routes', () => {
  expect(parseRoute('')).toEqual({ name: 'challenges', month: null })
  expect(parseRoute('#/')).toEqual({ name: 'challenges', month: null })
  expect(parseRoute('#/miesiac/2026-11')).toEqual({ name: 'challenges', month: '2026-11' })
  expect(parseRoute('#/dzis')).toEqual({ name: 'day', day: 'today' })
  expect(parseRoute('#/wczoraj')).toEqual({ name: 'day', day: 'yesterday' })
  expect(parseRoute('#/wyzwanie/12')).toEqual({ name: 'history', id: 12 })
  expect(parseRoute('#/garmin')).toEqual({ name: 'sync' })
  expect(parseRoute('#/nowe')).toEqual({ name: 'available' })
  expect(parseRoute('#/serie')).toEqual({ name: 'badges' })
  expect(parseRoute('#/cokolwiek')).toEqual({ name: 'challenges', month: null })
})

test('links round-trip through the parser', () => {
  expect(parseRoute(links.available)).toEqual({ name: 'available' })
  expect(parseRoute(links.challenges('2026-10'))).toEqual({ name: 'challenges', month: '2026-10' })
  expect(parseRoute(links.challenges())).toEqual({ name: 'challenges', month: null })
  expect(parseRoute(links.day('today'))).toEqual({ name: 'day', day: 'today' })
  expect(parseRoute(links.day('yesterday'))).toEqual({ name: 'day', day: 'yesterday' })
  expect(parseRoute(links.history(7))).toEqual({ name: 'history', id: 7 })
  expect(parseRoute(links.sync)).toEqual({ name: 'sync' })
  expect(parseRoute(links.badges)).toEqual({ name: 'badges' })
})
