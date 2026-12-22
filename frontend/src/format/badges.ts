import type { Badge } from '../api/types.ts'
import { formatValue } from './units.ts'

/** Garmin's badge categories (docs/garmin/integration.md, "Badges that are not challenges"). */
const CATEGORY_NAMES: Record<number, string> = {
  1: 'Aktywności',
  2: 'Bieganie',
  3: 'Kolarstwo',
  4: 'Wyzwania',
  5: 'Kroki',
  6: 'Funkcje Garmin Connect',
  7: 'Zdrowie i sen',
  8: 'Tacx',
  9: 'Nurkowanie',
  10: 'Golf',
}

const CATEGORY_ICONS: Record<number, string> = {
  1: '🏃',
  2: '🏃',
  3: '🚴',
  4: '🏁',
  5: '👟',
  6: '📱',
  7: '💤',
  8: '🚴',
  9: '🤿',
  10: '⛳',
}

const KEY_ICONS: [string, string][] = [
  ['sleep', '😴'],
  ['yoga', '🧘'],
  ['step', '👟'],
  ['walk', '🚶'],
  ['run', '🏃'],
  ['swim', '🏊'],
  ['cycl', '🚴'],
  ['hike', '🥾'],
]

const OTHER = 'Inne'

export function categoryName(categoryId: number | null): string {
  return (categoryId !== null && CATEGORY_NAMES[categoryId]) || OTHER
}

export function badgeIcon(badge: Pick<Badge, 'badgeKey' | 'categoryId'>): string {
  const key = badge.badgeKey ?? ''
  const byKey = KEY_ICONS.find(([part]) => key.includes(part))
  return byKey?.[1] ?? CATEGORY_ICONS[badge.categoryId ?? 0] ?? '🏅'
}

/** "12 dni z 30 dni (40%)", or the target alone while the progress is not known. */
export function badgeAmount(badge: Badge): string {
  const target = formatValue(badge.target, badge.unit, badge.unitId)
  if (badge.progress === null) {
    return `Cel: ${target}`
  }
  return `${formatValue(badge.progress, badge.unit, badge.unitId)} z ${target} (${badge.percent ?? 0}%)`
}

/** How many times a repeatable badge was earned, in words. */
export function earnedText(badge: Badge): string | null {
  switch (true) {
    case badge.earnedNumber === 0:
      return null
    case badge.earnedNumber === 1:
      return 'zdobyta raz'
    default:
      return `zdobyta ${badge.earnedNumber} razy`
  }
}
