import { expect, test } from 'vitest'
import { formatDay, formatMonth, formatRetry, monthOf, shiftMonth, warsawToday } from './time.ts'

test('a Warsaw day is taken from the local calendar, not UTC', () => {
  expect(warsawToday(new Date('2026-12-17T23:30:00Z'))).toBe('2026-12-18')
  expect(warsawToday(new Date('2026-12-18T10:00:00Z'))).toBe('2026-12-18')
})

test('months shift across years', () => {
  expect(shiftMonth('2026-12', 1)).toBe('2027-01')
  expect(shiftMonth('2026-01', -1)).toBe('2025-12')
  expect(shiftMonth('2026-06', 0)).toBe('2026-06')
  expect(monthOf('2026-12-18')).toBe('2026-12')
})

test('dates and months are in Polish', () => {
  expect(formatDay('2026-12-18')).toBe('18 grudnia')
  expect(formatMonth('2026-12')).toBe('grudzień 2026')
})

test('a retry delay is given in seconds or minutes', () => {
  expect(formatRetry(45)).toBe('45 s')
  expect(formatRetry(540)).toBe('9 min')
})
