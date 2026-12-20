import type { ChallengeView, DayProgress, PaceStatus, SyncRunView } from '../api/types.ts'
import { formatSigned } from './units.ts'
import { formatDateTime, formatTime } from './time.ts'

export const PACE_LABELS: Record<PaceStatus, string> = {
  DONE: 'Zaliczone',
  ON_TRACK: 'Na dobrej drodze',
  BEHIND: 'Do nadrobienia',
  MISSED: 'Nie udało się',
  UPCOMING: 'Jeszcze nie ruszyło',
  NOT_APPLICABLE: 'Bez tempa',
}

export const PACE_TONES: Record<PaceStatus, string> = {
  DONE: 'good',
  ON_TRACK: 'good',
  BEHIND: 'warn',
  MISSED: 'bad',
  UPCOMING: 'muted',
  NOT_APPLICABLE: 'muted',
}

export const SOURCE_LABELS: Record<ChallengeView['source'], string> = {
  BADGE: 'Wyzwanie Garmin',
  VIRTUAL: 'Wirtualne',
  AD_HOC: 'Tygodniowe',
}

export const TRIGGER_LABELS: Record<SyncRunView['trigger'], string> = {
  SCHEDULED: 'zaplanowana',
  STARTUP: 'przy starcie',
  AUTOMATIC: 'automatyczna',
  MANUAL: 'ręczna',
}

export const RUN_STATUS_LABELS: Record<SyncRunView['status'], string> = {
  RUNNING: 'trwa',
  OK: 'udana',
  PARTIAL: 'częściowa',
  FAILED: 'nieudana',
}

export const SOURCE_STATUS_LABELS: Record<NonNullable<SyncRunView['badgeStatus']>, string> = {
  OK: 'ok',
  FAILED: 'błąd',
  SKIPPED: 'pominięte',
}

export const ERROR_LABELS: Record<string, string> = {
  FORBIDDEN: 'Garmin zablokował klienta (403); kolejna synchronizacja spróbuje ponownie.',
  RATE_LIMITED: 'Garmin ograniczył liczbę zapytań (429); kolejna synchronizacja spróbuje ponownie.',
  UNAVAILABLE: 'Garmin jest niedostępny.',
  BAD_RESPONSE: 'Garmin zwrócił nieoczekiwaną odpowiedź.',
  LOGIN_REQUIRED: 'Wymagane ponowne logowanie do Garmina.',
  NO_TOKENS: 'Brak tokenów Garmina.',
  NOT_CONFIGURED: 'Brak lub błędny klucz szyfrowania tokenów.',
  INTERRUPTED: 'Synchronizację przerwało zatrzymanie aplikacji.',
  INTERNAL: 'Błąd wewnętrzny aplikacji.',
}

export const QUALITY_LABELS: Record<DayProgress['quality'], string> = {
  COMPLETE: 'dzień pełny',
  FROM_START: 'od startu wyzwania',
  SPANS_DAYS: 'obejmuje wcześniejsze dni',
  IN_PROGRESS: 'dzień trwa',
  NOT_CLOSED: 'dzień niedomknięty',
  PARTIAL: 'od pierwszego odczytu',
  BASELINE: 'pierwszy odczyt',
  NO_DATA: 'brak danych',
}

/** `exact` is true only for a delta that is exactly one day's progress; everything else is shown as an estimate or a gap. */
export type DeltaText = { text: string; note: string | null; exact: boolean }

function at(instant: string | null): string {
  return instant ? formatTime(instant) : '?'
}

function since(day: DayProgress): string {
  return day.baseAt ? formatDateTime(day.baseAt) : 'poprzedniego odczytu'
}

/** Describes a day's delta without ever presenting an estimate or a gap as an exact number. */
export function describeDelta(day: DayProgress, challenge: Pick<ChallengeView, 'unit' | 'unitId'>): DeltaText {
  const amount = day.delta === null ? null : formatSigned(day.delta, challenge.unit, challenge.unitId)
  switch (day.quality) {
    case 'COMPLETE':
    case 'FROM_START':
      return { text: amount ?? '—', note: null, exact: true }
    case 'IN_PROGRESS':
      return day.includesEarlierDays
        ? { text: `≈ ${amount} łącznie`, note: `Dzień trwa (stan z ${at(day.endAt)}); wynik zawiera też postęp z wcześniejszych dni, liczony od ${since(day)}.`, exact: false }
        : { text: `${amount} do tej pory`, note: `Dzień trwa, stan z ${at(day.endAt)}.`, exact: false }
    case 'NOT_CLOSED':
      return day.includesEarlierDays
        ? {
            text: `co najmniej ${amount} łącznie`,
            note: `Brak wieczornego odczytu (stan z ${at(day.endAt)}); wynik zawiera też postęp z wcześniejszych dni, liczony od ${since(day)}, więc nie jest wynikiem samego dnia.`,
            exact: false,
          }
        : {
            text: `co najmniej ${amount}`,
            note: `Brak wieczornego odczytu: wynik tylko do ${at(day.endAt)}, reszta trafi do następnego dnia z odczytem.`,
            exact: false,
          }
    case 'SPANS_DAYS':
      return {
        text: `≈ ${amount}`,
        note: `Zawiera też postęp z wcześniejszych dni, liczony od ${since(day)}.`,
        exact: false,
      }
    case 'PARTIAL':
      return { text: `≥ ${amount}`, note: `Liczone od pierwszego odczytu (${since(day)}), bez wcześniejszej części dnia.`, exact: false }
    case 'BASELINE':
      return { text: 'bez zmiany do pokazania', note: 'Pierwszy odczyt wyzwania w toku — punkt odniesienia, nie wynik dnia.', exact: false }
    case 'NO_DATA':
      return { text: 'brak danych', note: 'Tego dnia nie było odczytu; to nie znaczy, że postęp wyniósł zero.', exact: false }
  }
}
