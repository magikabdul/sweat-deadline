import { expect, test } from 'vitest'
import type { DayProgress } from '../api/types.ts'
import { describeDelta } from './labels.ts'

const STEPS = { unit: 'STEPS', unitId: 5 } as const

function day(quality: DayProgress['quality'], delta: number | null): DayProgress {
  return {
    date: '2026-12-17',
    progress: 100,
    delta,
    quality,
    baseDate: '2026-12-15',
    baseAt: '2026-12-15T22:45:00Z',
    endAt: '2026-12-17T12:10:00Z',
    closed: false,
    includesEarlierDays: false,
    fullDay: false,
  }
}

test('only a complete day or one from the start is an exact number', () => {
  expect(describeDelta(day('COMPLETE', 1500), STEPS)).toMatchObject({ text: '+1\u00a0500 kroków', exact: true })
  expect(describeDelta(day('FROM_START', 10), STEPS).exact).toBe(true)
  expect(describeDelta(day('COMPLETE', null), STEPS).text).toBe('—')
})

test('every other quality is an estimate or a gap, with a note', () => {
  const cases: [DayProgress['quality'], number | null, string][] = [
    ['IN_PROGRESS', 500, 'do tej pory'],
    ['NOT_CLOSED', 500, 'co najmniej'],
    ['SPANS_DAYS', 500, '≈'],
    ['PARTIAL', 500, '≥'],
    ['BASELINE', null, 'bez zmiany'],
    ['NO_DATA', null, 'brak danych'],
  ]
  for (const [quality, delta, text] of cases) {
    const described = describeDelta(day(quality, delta), STEPS)
    expect(described.exact).toBe(false)
    expect(described.text).toContain(text)
    expect(described.note).not.toBeNull()
  }
})

test('a missing reading is never shown as zero', () => {
  const described = describeDelta(day('NO_DATA', null), STEPS)
  expect(described.text).not.toMatch(/\d/)
  expect(described.note).toContain('nie znaczy, że postęp wyniósł zero')
})

test('a span without a base reading still gives a readable note', () => {
  const described = describeDelta({ ...day('SPANS_DAYS', 5), baseAt: null, endAt: null }, STEPS)
  expect(described.note).toContain('poprzedniego odczytu')
})

test('an open or unclosed day that includes earlier days is not described as that day\u2019s progress', () => {
  const spans = { ...day('IN_PROGRESS', 500), includesEarlierDays: true }
  const open = describeDelta(spans, STEPS)
  expect(open.text).toContain('łącznie')
  expect(open.text).not.toContain('do tej pory')
  expect(open.note).toContain('wcześniejszych dni')

  const unclosed = describeDelta({ ...day('NOT_CLOSED', 500), includesEarlierDays: true }, STEPS)
  expect(unclosed.text).toContain('co najmniej')
  expect(unclosed.text).toContain('łącznie')
  expect(unclosed.note).toContain('nie jest wynikiem samego dnia')
})
