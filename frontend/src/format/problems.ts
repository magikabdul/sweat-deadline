import type { SourceProblem } from '../api/types.ts'
import { formatDateTime } from './time.ts'

const SOURCE_LABELS: Record<NonNullable<SourceProblem['source']>, string> = {
  BADGE: 'listę wyzwań Garmin',
  VIRTUAL: 'wyzwania wirtualne',
  AD_HOC: 'tygodniowe wyzwanie krokowe',
  AVAILABLE: 'nowe wyzwania do dołączenia',
}

function lastRead(problem: SourceProblem): string {
  return problem.lastGoodRead ? `ostatni dobry odczyt: ${formatDateTime(problem.lastGoodRead)}` : 'nigdy nie odczytano'
}

function source(problem: SourceProblem): string {
  return problem.source ? SOURCE_LABELS[problem.source] : 'wyzwania'
}

/** What the owner reads when a Garmin source stopped working; the e-mail uses the same words. */
export function problemText(problem: SourceProblem): string {
  switch (problem.problem) {
    case 'LOGIN':
      return `Garmin wymaga ponownego logowania — dane wyzwań nie odświeżają się (${lastRead(problem)}). Uruchom tools/garmin-login.`
    case 'REFUSED':
      return `Garmin nie odpowiada na zapytania o ${source(problem)} (${lastRead(problem)}). Aplikacja próbuje dalej sama.`
    case 'CHANGED':
      return `Garmin zmienił odpowiedź dla: ${source(problem)} (${lastRead(problem)}). Aplikacja nie potrafi jej odczytać — potrzebna poprawka kodu.`
  }
}

/** Whether the owner must act (log in, fix the code) rather than wait. */
export function problemTone(problem: SourceProblem): 'bad' | 'warn' {
  return problem.problem === 'REFUSED' ? 'warn' : 'bad'
}
