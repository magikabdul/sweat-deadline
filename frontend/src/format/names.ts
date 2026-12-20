import type { ChallengeView } from '../api/types.ts'

/** Polish titles by Garmin's badge key without its month suffix (`_2026_12`); unknown challenges keep Garmin's name. */
const TITLES: Record<string, string> = {
  challenge_total_run_300km: 'Bieganie – etap 4',
  challenge_total_walk_92mi: 'Chodzenie – etap 4',
  challenge_total_25_likes: 'Polubienia',
  challenge_1000_meters_hiking: 'Epickie wędrówki',
  challenge_total_descent_500m: 'Zbiegi biegowe',
  challenge_total_walk_15_hours: 'Czas na spacer',
  challenge_total_strength_4hr: 'Siłowe przyrosty',
  challenge_4_strength: 'Aktywność na żywo',
  challenge_total_step_300k: 'Miesiąc kroków',
  challenge_cardio_3_hours: 'Intensywne cardio',
  challenge_total_run_50miles: 'Bieg na 50 mil',
  challenge_5_midday_activities: 'Aktywność w południe',
  challenge_walking_average_pace: 'Szybki marsz',
  challenge_total_8000_calories: 'Spalanie kalorii',
  challenge_walking_3_hours: 'Spacery z pulsem',
  challenge_12_days_of_fitness: '12 dni fitnessu',
  challenge_total_activity_20: 'Aktywny miesiąc',
  challenge_hrv_balanced: 'Zrównoważone HRV',
  challenge_run_15k: 'Bieg na 15 km',
  challenge_body_battery: 'Doładowanie Body Battery',
  challenge_ciq_watchface: 'Odkrywanie Connect IQ',
  challenge_meditations: 'Medytacje',
  challenge_total_yoga_4hr: 'Wojownik (joga)',
  challenge_stress_level: 'Niski poziom stresu',
  challenge_pacepro_15_sec: 'PacePro',
  challenge_top_3_weekly_steps: 'Podium kroków',
  challenge_top_3_weeklysteps: 'Podium kroków',
  challenge_weekly_intensity: 'Intensywny miesiąc',
  challenge_walk_3mi: 'Spacer weekendowy',
  virtual_hike_appalachian_trail: 'Szlak Appalachów',
  virtual_climb_k2: 'K2',
}

const MONTH_SUFFIX = /_\d{4}_\d{2}$/
/** The weekly step challenge's level changes between weeks. */
const WEEKLY_STEPS = /^adhoc_steps_(\d+)k$/

export function challengeName(challenge: Pick<ChallengeView, 'name' | 'badgeKey'>): string {
  const base = challenge.badgeKey?.replace(MONTH_SUFFIX, '')
  const weekly = base?.match(WEEKLY_STEPS)
  if (weekly) {
    return `Tygodniowe ${weekly[1]} tys. kroków`
  }
  return (base && TITLES[base]) || challenge.name
}

const CATEGORY_ICONS: Record<number, string> = {
  1: '🏃',
  4: '👟',
  5: '🚶',
  6: '🧘',
  7: '🏋️',
  8: '🥾',
  9: '⚡',
  11: '🫀',
  12: '🥾',
  13: '🏔️',
  14: '🏅',
  15: '💚',
}

const KEY_ICONS: [string, string][] = [
  ['calories', '🔥'],
  ['likes', '👍'],
  ['meditation', '🧘'],
  ['body_battery', '🔋'],
  ['stress', '😌'],
  ['hrv', '💓'],
  ['ciq', '⌚'],
  ['descent', '⛰️'],
]

/** A glyph for the challenge: by a telling part of its key first, then by Garmin's sport category. */
export function challengeIcon(challenge: Pick<ChallengeView, 'badgeKey' | 'categoryId'>): string {
  const key = challenge.badgeKey ?? ''
  const byKey = KEY_ICONS.find(([part]) => key.includes(part))
  return byKey?.[1] ?? CATEGORY_ICONS[challenge.categoryId ?? 0] ?? '🏁'
}
