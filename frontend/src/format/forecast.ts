import type { ChallengeView, Forecast } from '../api/types.ts'
import { formatValue } from './units.ts'
import { formatDayShort } from './time.ts'

/** The goal is practically out of reach (forecast `UNREALISTIC`): nothing is left to catch up. */
export function isLost(challenge: Pick<ChallengeView, 'forecast'>): boolean {
  return challenge.forecast?.status === 'UNREALISTIC'
}

export type ForecastLine = { text: string; tone: 'good' | 'bad' | 'muted' }

function daysWord(count: number): string {
  return count === 1 ? '1 dzień' : `${count} dni`
}

function onTime({ finishDate, daysLate }: Forecast): string {
  const date = formatDayShort(finishDate ?? '')
  const margin = (daysLate ?? 0) >= 0 ? 'w ostatnim dniu' : `${daysWord(-(daysLate ?? 0))} przed końcem`
  return `Prognoza: cel ${date}, ${margin}`
}

function text(challenge: ChallengeView, forecast: Forecast): string {
  switch (forecast.status) {
    case 'ON_TIME':
      return onTime(forecast)
    case 'LATE':
      return `Zagrożone: przy obecnym tempie cel dopiero ${formatDayShort(forecast.finishDate ?? '')}, ${daysWord(forecast.daysLate ?? 0)} po terminie`
    case 'WITHIN_REACH':
      return 'W zasięgu: wystarczy jeden aktywny dzień'
    case 'UNREALISTIC':
      return unrealistic(challenge)
    case 'NO_PROGRESS':
      return 'Zagrożone: brak postępu w ostatnich dniach'
    case 'TOO_FEW_DAYS':
      return 'Za mało danych na prognozę'
  }
}

/** Nothing made at all is told apart: the other wording speaks of days that did not reach the pace. */
function unrealistic(challenge: ChallengeView): string {
  const { unit, unitId, pace } = challenge
  return (challenge.progress ?? 0) === 0
    ? 'Nierealne: brak postępu od początku wyzwania'
    : `Nierealne: potrzeba ${formatValue(pace.requiredPerDay ?? 0, unit, unitId)} dziennie, a tyle nie padało przez wystarczająco wiele dni — cel praktycznie nie do zrobienia`
}

function tone(forecast: Forecast): ForecastLine['tone'] {
  if (forecast.atRisk) {
    return 'bad'
  }
  return forecast.status === 'ON_TIME' || forecast.status === 'WITHIN_REACH' ? 'good' : 'muted'
}

/** The forecast in words; null when the challenge is not forecast. */
export function forecastLine(challenge: ChallengeView): ForecastLine | null {
  const { forecast } = challenge
  if (forecast === null) {
    return null
  }
  const approx = forecast.approximate && forecast.status !== 'TOO_FEW_DAYS' ? ' (orientacyjnie)' : ''
  return { text: text(challenge, forecast) + approx, tone: tone(forecast) }
}
