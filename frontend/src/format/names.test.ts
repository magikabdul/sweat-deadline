import { expect, test } from 'vitest'
import { challengeIcon, challengeName } from './names.ts'

test('a known badge key gives a Polish title whatever the month or year', () => {
  expect(challengeName({ name: 'December Calorie Burn', badgeKey: 'challenge_total_8000_calories_2026_12' })).toBe('Spalanie kalorii')
  expect(challengeName({ name: 'January Calorie Burn', badgeKey: 'challenge_total_8000_calories_2027_01' })).toBe('Spalanie kalorii')
  expect(challengeName({ name: 'K2', badgeKey: 'virtual_climb_k2' })).toBe('K2')
})

test('an unknown or missing key keeps Garmin’s name', () => {
  expect(challengeName({ name: 'Brand New', badgeKey: 'challenge_something_new_2026_12' })).toBe('Brand New')
  expect(challengeName({ name: 'No Key', badgeKey: null })).toBe('No Key')
})

test('the icon follows the key first, then the sport category, then a flag', () => {
  expect(challengeIcon({ badgeKey: 'challenge_total_8000_calories_2026_12', categoryId: 15 })).toBe('🔥')
  expect(challengeIcon({ badgeKey: 'challenge_run_15k_2026_12', categoryId: 1 })).toBe('🏃')
  expect(challengeIcon({ badgeKey: null, categoryId: 999 })).toBe('🏁')
  expect(challengeIcon({ badgeKey: null, categoryId: null })).toBe('🏁')
})

test('the weekly step challenge is named after its level of the week', () => {
  expect(challengeName({ name: 'Weekly 60K steps', badgeKey: 'adhoc_steps_60k' })).toBe('Tygodniowe 60 tys. kroków')
})
