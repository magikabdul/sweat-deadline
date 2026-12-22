import { expect, test } from 'vitest'
import type { Badge } from '../api/types.ts'
import { badgeAmount, badgeIcon, categoryName, earnedText } from './badges.ts'

const BADGE: Badge = {
  id: 1,
  name: 'Thirty Good Nights',
  badgeKey: 'sleep_30_days',
  categoryId: 7,
  unit: 'DAYS',
  unitId: 4,
  target: 30,
  progress: 12,
  percent: 40,
  remaining: 18,
  repeatable: true,
  earnedNumber: 0,
  earnedDate: null,
  progressReadAt: null,
  trackedAt: null,
  hiddenAt: null,
}

test('the amount shows the progress against the target, or the target alone while it is unknown', () => {
  expect(badgeAmount(BADGE)).toBe('12 dni z 30 dni (40%)')
  expect(badgeAmount({ ...BADGE, progress: null, percent: null })).toBe('Cel: 30 dni')
  expect(badgeAmount({ ...BADGE, progress: 30, percent: null })).toBe('30 dni z 30 dni (0%)')
})

test('how often a badge was earned is told in words', () => {
  expect(earnedText(BADGE)).toBeNull()
  expect(earnedText({ ...BADGE, earnedNumber: 1 })).toBe('zdobyta raz')
  expect(earnedText({ ...BADGE, earnedNumber: 3 })).toBe('zdobyta 3 razy')
})

test('the icon follows the key first and the category second, and unknown categories are "Inne"', () => {
  expect(badgeIcon(BADGE)).toBe('😴')
  expect(badgeIcon({ badgeKey: 'unknown_thing', categoryId: 3 })).toBe('🚴')
  expect(badgeIcon({ badgeKey: null, categoryId: null })).toBe('🏅')
  expect(categoryName(7)).toBe('Zdrowie i sen')
  expect(categoryName(99)).toBe('Inne')
  expect(categoryName(null)).toBe('Inne')
})
