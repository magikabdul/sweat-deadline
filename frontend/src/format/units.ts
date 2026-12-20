import type { Standing, ChallengeUnit } from '../api/types.ts'

const NUMBER = new Intl.NumberFormat('pl-PL', { maximumFractionDigits: 0, useGrouping: 'always' })
const ONE_DECIMAL = new Intl.NumberFormat('pl-PL', { maximumFractionDigits: 1 })
const TWO_DECIMALS = new Intl.NumberFormat('pl-PL', { maximumFractionDigits: 2 })
const PLURALS = new Intl.PluralRules('pl-PL')

const METRES_IN_KM = 1000
const SECONDS_IN_MINUTE = 60
const SECONDS_IN_HOUR = 3600

/** Polish noun forms: one, few, many (also used for fractions). */
const WORDS: Partial<Record<ChallengeUnit, readonly [string, string, string]>> = {
  STEPS: ['krok', 'kroki', 'kroków'],
  ACTIVITIES: ['aktywność', 'aktywności', 'aktywności'],
  DAYS: ['dzień', 'dni', 'dni'],
  LIKES: ['polubienie', 'polubienia', 'polubień'],
}

function word(unit: ChallengeUnit, value: number): string {
  const forms = WORDS[unit]
  if (!forms) {
    return ''
  }
  switch (PLURALS.select(value)) {
    case 'one':
      return forms[0]
    case 'few':
      return forms[1]
    default:
      return forms[2]
  }
}

export function formatDuration(seconds: number): string {
  const total = Math.round(Math.abs(seconds))
  const hours = Math.floor(total / SECONDS_IN_HOUR)
  const minutes = Math.floor((total % SECONDS_IN_HOUR) / SECONDS_IN_MINUTE)
  const rest = total % SECONDS_IN_MINUTE
  switch (true) {
    case hours > 0:
      return minutes > 0 ? `${hours} h ${minutes} min` : `${hours} h`
    case minutes > 0:
      return rest > 0 && minutes < 10 ? `${minutes} min ${rest} s` : `${minutes} min`
    default:
      return `${rest} s`
  }
}

function formatDistance(metres: number): string {
  return `${ONE_DECIMAL.format(metres / METRES_IN_KM)} km`
}

function formatSwim(metres: number): string {
  return Math.abs(metres) >= METRES_IN_KM ? formatDistance(metres) : `${NUMBER.format(metres)} m`
}

/** A value in the challenge's base unit as a human-readable amount with its unit. */
export function formatValue(value: number, unit: ChallengeUnit, unitId: number | null = null): string {
  switch (unit) {
    case 'DISTANCE_M':
      return formatDistance(value)
    case 'SWIM_M':
      return formatSwim(value)
    case 'ELEVATION_M':
      return `${NUMBER.format(value)} m`
    case 'SECONDS':
      return formatDuration(value)
    case 'ACTIVE_CALORIES':
      return `${NUMBER.format(value)} kcal`
    case 'COUNT':
    case 'NONE':
      return formatCount(value)
    case 'UNKNOWN':
      return `${TWO_DECIMALS.format(value)} (jednostka nieznana${unknownId(unitId)})`
    default:
      return `${formatCount(value)} ${word(unit, value)}`
  }
}

function unknownId(unitId: number | null): string {
  return unitId === null ? '' : `, id ${unitId}`
}

const FRACTION_LIMIT = 10

/** Whole counts as they are; a small fraction (a required pace per day) keeps up to two decimals, a large one is rounded. */
function formatCount(value: number): string {
  return Number.isInteger(value) || Math.abs(value) >= FRACTION_LIMIT ? NUMBER.format(value) : TWO_DECIMALS.format(value)
}

const SIGNS = ['−', '', '+']

export function formatSigned(value: number, unit: ChallengeUnit, unitId: number | null = null): string {
  const sign = SIGNS[Math.sign(value) + 1]
  return `${sign}${formatValue(Math.abs(value), unit, unitId)}`
}

/** What a synchronisation brought, in words. */
export function changedChallenges(count: number): string {
  switch (true) {
    case count === 0:
      return 'bez zmian w wyzwaniach'
    case count === 1:
      return 'zmienił się postęp w 1 wyzwaniu'
    default:
      return `zmienił się postęp w ${count} wyzwaniach`
  }
}

/** The weekly ranking's distance to the podium's edge, in words. */
export function formatRankGap(standing: Standing, unit: ChallengeUnit, unitId: number | null, ended = false): string {
  const { gap, onPodium } = standing
  if (gap === null) {
    return onPodium ? 'Nikogo poniżej podium' : 'Strata do podium nieznana'
  }
  const steps = formatValue(gap, unit, unitId)
  if (onPodium) {
    return `Przewaga ${steps} nad 4. miejscem`
  }
  return ended ? `Do podium zabrakło ${steps}` : `Brakuje ${steps} do podium`
}

/** The owner's part of the 3rd place's steps, for a week below the podium. */
export function share(own: number | null, rival: number | null): number {
  return rival ? Math.min((own ?? 0) / rival, 1) : 0
}
