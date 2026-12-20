import { api, startSync } from './api/client.ts'
import type { SyncRunView, SyncState } from './api/types.ts'
import type { Toast, Toaster } from './components/toastContext.ts'
import { ERROR_LABELS } from './format/labels.ts'
import { formatRetry } from './format/time.ts'
import { changedChallenges } from './format/units.ts'

const POLL_MS = 1_000
const GIVE_UP_AFTER_POLLS = 180

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

function finished(state: SyncState, started: SyncRunView): SyncRunView | null {
  const run = state.lastRun
  return run && run.id >= started.id && run.status !== 'RUNNING' ? run : null
}

async function untilFinished(started: SyncRunView): Promise<SyncRunView | null> {
  for (let poll = 0; poll < GIVE_UP_AFTER_POLLS; poll += 1) {
    await wait(POLL_MS)
    const run = finished(await api.syncState(), started)
    if (run) {
      return run
    }
  }
  return null
}

function reason(run: SyncRunView): string {
  return run.errorCode ? (ERROR_LABELS[run.errorCode] ?? run.errorCode) : 'brak szczegółów.'
}

export function resultToast(run: SyncRunView | null): Toast {
  switch (run?.status) {
    case 'OK':
      return { tone: 'good', text: `Synchronizacja zakończona: ${changedChallenges(run.changed ?? 0)}.` }
    case 'PARTIAL':
      return {
        tone: 'warn',
        text: `Synchronizacja częściowa: ${changedChallenges(run.changed ?? 0)}. Powód: ${reason(run)}`,
      }
    case 'FAILED':
      return { tone: 'bad', text: `Synchronizacja nieudana: ${reason(run)}` }
    default:
      return { tone: 'warn', text: 'Synchronizacja trwa dłużej niż zwykle — sprawdź stan za chwilę.' }
  }
}

function tooSoonText(retryAfterSeconds: number | null): string {
  const when = retryAfterSeconds === null ? 'za kilka minut' : `za ${formatRetry(retryAfterSeconds)}`
  return `Poprzednia synchronizacja była mniej niż 10 minut temu, dane są świeże. Spróbuj ${when}.`
}

/**
 * The manual synchronisation from the button to its end, told in toasts. `refresh` reloads the state the views hang
 * on, both when it starts and when it ends.
 */
export async function runManualSync(toaster: Toaster, refresh: () => unknown): Promise<void> {
  let progress: number | null = null
  try {
    const outcome = await startSync()
    switch (outcome.kind) {
      case 'STARTED': {
        progress = toaster.show({ tone: 'info', text: 'Synchronizacja z Garminem ruszyła…', sticky: true })
        refresh()
        toaster.show(resultToast(await untilFinished(outcome.run)))
        break
      }
      case 'RUNNING':
        toaster.show({ tone: 'warn', text: 'Synchronizacja już trwa — dane odświeżą się po jej zakończeniu.' })
        break
      case 'TOO_SOON':
        toaster.show({ tone: 'warn', text: tooSoonText(outcome.retryAfterSeconds) })
        break
    }
  } catch (failure) {
    toaster.show({ tone: 'bad', text: `Nie udało się zsynchronizować (${(failure as Error).message}).` })
  } finally {
    if (progress !== null) {
      toaster.dismiss(progress)
    }
    refresh()
  }
}
