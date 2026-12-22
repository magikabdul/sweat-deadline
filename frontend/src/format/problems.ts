import type { SourceProblem } from '../api/types.ts'
import { formatDateTime } from './time.ts'

const SOURCE_LABELS: Record<NonNullable<SourceProblem['source']>, string> = {
  BADGE: 'listę wyzwań Garmin',
  VIRTUAL: 'wyzwania wirtualne',
  AD_HOC: 'tygodniowe wyzwanie krokowe',
  AVAILABLE: 'nowe wyzwania do dołączenia',
  BADGE_PROGRESS: 'serie i odznaki',
  WATCH: 'zegarek',
}

function lastRead(problem: SourceProblem): string {
  return problem.lastGoodRead ? `ostatni dobry odczyt: ${formatDateTime(problem.lastGoodRead)}` : 'nigdy nie odczytano'
}

function source(problem: SourceProblem): string {
  return problem.source ? SOURCE_LABELS[problem.source] : 'wyzwania'
}

const LOGIN_TEXT = (problem: SourceProblem) =>
  `Garmin wymaga ponownego logowania — dane wyzwań nie odświeżają się (${lastRead(problem)}). Uruchom tools/garmin-login.`

const HOURLY = 'Postęp wyzwań odświeża się więc mniej więcej raz na godzinę, a nie zaraz po synchronizacji zegarka.'

function pausedText(problem: SourceProblem, syncBackoffUntil: string): string {
  return `Nie można sprawdzić, kiedy zegarek wysłał dane do Garmin (${lastRead(problem)}), a po błędach Garmin automatyczne odświeżanie postępu jest wstrzymane do ${formatDateTime(syncBackoffUntil)}; poranna i wieczorna synchronizacja, e-maile i przycisk synchronizacji działają.`
}

function refusedWatchText(problem: SourceProblem, syncBackoffUntil: string | null): string {
  if (syncBackoffUntil) {
    return pausedText(problem, syncBackoffUntil)
  }
  return `Nie można sprawdzić, kiedy zegarek wysłał dane do Garmin (${lastRead(problem)}). ${HOURLY} Aplikacja próbuje dalej sama.`
}

/** The failing watch check: the data is read, only the refresh right after an upload is lost (or paused too). */
function watchText(problem: SourceProblem, syncBackoffUntil: string | null): string {
  switch (problem.problem) {
    case 'LOGIN':
      return LOGIN_TEXT(problem)
    case 'REFUSED':
      return refusedWatchText(problem, syncBackoffUntil)
    case 'CHANGED':
      return `Garmin zmienił odpowiedź na pytanie o czas wysłania danych przez zegarek (${lastRead(problem)}). ${HOURLY} Potrzebna poprawka kodu.`
  }
}

/** What the owner reads when a Garmin source stopped working; the e-mail uses the same words. */
export function problemText(problem: SourceProblem, syncBackoffUntil: string | null = null): string {
  if (problem.source === 'WATCH') {
    return watchText(problem, syncBackoffUntil)
  }
  switch (problem.problem) {
    case 'LOGIN':
      return LOGIN_TEXT(problem)
    case 'REFUSED':
      return `Garmin nie odpowiada na zapytania o ${source(problem)} (${lastRead(problem)}). Aplikacja próbuje dalej sama.`
    case 'CHANGED':
      return `Garmin zmienił odpowiedź dla: ${source(problem)} (${lastRead(problem)}). Aplikacja nie potrafi jej odczytać — potrzebna poprawka kodu.`
  }
}

/** Whether the problem leaves the challenges old: neither the watch check nor the badge lists do. */
export function affectsLists(problem: SourceProblem): boolean {
  return problem.source !== 'WATCH' && problem.source !== 'BADGE_PROGRESS'
}

/** Whether the owner must act (log in, fix the code), only wait, or merely knows a refresh is slower. */
export function problemTone(problem: SourceProblem): 'bad' | 'warn' | 'info' {
  if ((problem.source === 'WATCH' || problem.source === 'BADGE_PROGRESS') && problem.problem !== 'LOGIN') {
    return 'info'
  }
  return problem.problem === 'REFUSED' ? 'warn' : 'bad'
}
