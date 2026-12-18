import { expect, test } from 'vitest'
import { formatDuration, formatSigned, formatValue } from './units.ts'

test('distance in metres is shown in kilometres, swimming stays in metres below a kilometre', () => {
  expect(formatValue(52_683.66, 'DISTANCE_M')).toBe('52,7 km')
  expect(formatValue(750, 'SWIM_M')).toBe('750 m')
  expect(formatValue(2_500, 'SWIM_M')).toBe('2,5 km')
  expect(formatValue(1_000, 'ELEVATION_M')).toBe('1\u00a0000 m')
})

test('seconds become hours and minutes', () => {
  expect(formatDuration(9_167.75)).toBe('2 h 32 min')
  expect(formatDuration(7_200)).toBe('2 h')
  expect(formatDuration(125)).toBe('2 min 5 s')
  expect(formatDuration(900)).toBe('15 min')
  expect(formatDuration(45)).toBe('45 s')
  expect(formatValue(54_000, 'SECONDS')).toBe('15 h')
})

test('countable units use Polish plural forms', () => {
  expect(formatValue(1, 'STEPS')).toBe('1 krok')
  expect(formatValue(3, 'STEPS')).toBe('3 kroki')
  expect(formatValue(81_697, 'STEPS')).toBe('81 697 kroków')
  expect(formatValue(1, 'DAYS')).toBe('1 dzień')
  expect(formatValue(7, 'DAYS')).toBe('7 dni')
  expect(formatValue(5, 'LIKES')).toBe('5 polubień')
  expect(formatValue(2, 'ACTIVITIES')).toBe('2 aktywności')
  expect(formatValue(0.14, 'ACTIVITIES')).toBe('0,14 aktywności')
})

test('active calories carry kcal and a plain count has no unit', () => {
  expect(formatValue(5_419, 'ACTIVE_CALORIES')).toBe('5000 kcal'.replace('5000', '5 419'))
  expect(formatValue(2, 'COUNT')).toBe('2')
  expect(formatValue(0.5, 'COUNT')).toBe('0,5')
  expect(formatValue(3, 'NONE')).toBe('3')
})

test('an unknown unit shows the raw number and says so', () => {
  expect(formatValue(3, 'UNKNOWN', 6)).toBe('3 (jednostka nieznana, id 6)')
  expect(formatValue(3, 'UNKNOWN')).toBe('3 (jednostka nieznana)')
})

test('signed values carry a plus or a real minus sign', () => {
  expect(formatSigned(1_200, 'DISTANCE_M')).toBe('+1,2 km')
  expect(formatSigned(-1_200, 'DISTANCE_M')).toBe('−1,2 km')
  expect(formatSigned(0, 'STEPS')).toBe('0 kroków')
})
