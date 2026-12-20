const ZONE = 'Europe/Warsaw'

const DAY = new Intl.DateTimeFormat('pl-PL', { day: 'numeric', month: 'long', timeZone: ZONE })
const DAY_SHORT = new Intl.DateTimeFormat('pl-PL', { day: 'numeric', month: 'short', timeZone: ZONE })
const WEEKDAY_DAY = new Intl.DateTimeFormat('pl-PL', {
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  timeZone: ZONE,
})
const TIME = new Intl.DateTimeFormat('pl-PL', { hour: '2-digit', minute: '2-digit', timeZone: ZONE })
const DATE_TIME = new Intl.DateTimeFormat('pl-PL', {
  day: 'numeric',
  month: 'short',
  hour: '2-digit',
  minute: '2-digit',
  timeZone: ZONE,
})
const MONTH = new Intl.DateTimeFormat('pl-PL', { month: 'long', year: 'numeric', timeZone: 'UTC' })
const WARSAW_DAY = new Intl.DateTimeFormat('en-CA', { timeZone: ZONE })

/** An ISO date (`2026-12-11`) is a calendar day, so it is read at noon UTC to avoid zone shifts. */
function atNoon(isoDate: string): Date {
  return new Date(`${isoDate}T12:00:00Z`)
}

export const formatDay = (isoDate: string) => DAY.format(atNoon(isoDate))
export const formatDayShort = (isoDate: string) => DAY_SHORT.format(atNoon(isoDate))
export const formatWeekdayDay = (isoDate: string) => WEEKDAY_DAY.format(atNoon(isoDate))
export const formatTime = (instant: string) => TIME.format(new Date(instant))
export const formatDateTime = (instant: string) => DATE_TIME.format(new Date(instant))
export const formatMonth = (month: string) => MONTH.format(new Date(`${month}-15T12:00:00Z`))

/** Today in Warsaw as `YYYY-MM-DD`. */
export function warsawToday(now: Date = new Date()): string {
  return WARSAW_DAY.format(now)
}

/** The time alone for today, with the date for an earlier day. */
export function formatSince(instant: string, now: Date = new Date()): string {
  return warsawToday(new Date(instant)) === warsawToday(now) ? formatTime(instant) : formatDateTime(instant)
}

export function monthOf(isoDate: string): string {
  return isoDate.slice(0, 7)
}

export function shiftMonth(month: string, delta: number): string {
  const [year, number] = month.split('-').map(Number)
  const index = year * 12 + (number - 1) + delta
  return `${Math.floor(index / 12)}-${String((index % 12) + 1).padStart(2, '0')}`
}

export function formatRetry(seconds: number): string {
  const minutes = Math.ceil(seconds / 60)
  return seconds >= 90 ? `${minutes} min` : `${Math.ceil(seconds)} s`
}
