import { useState } from 'react'
import { startSync } from '../api/client.ts'
import type { SyncRunView, SyncState } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import {
  ERROR_LABELS,
  RUN_STATUS_LABELS,
  SOURCE_STATUS_LABELS,
  TRIGGER_LABELS,
} from '../format/labels.ts'
import { formatDateTime, formatRetry } from '../format/time.ts'
import type { Loaded } from '../useAsync.ts'

type Feedback = { tone: 'good' | 'warn' | 'bad'; text: string } | null

function sourceText(label: string, status: SyncRunView['badgeStatus']): string {
  return `${label}: ${status ? SOURCE_STATUS_LABELS[status] : '—'}`
}

function Run({ title, run }: Readonly<{ title: string; run: SyncRunView | null }>) {
  if (run === null) {
    return (
      <div className="panel">
        <h3>{title}</h3>
        <p className="muted">Jeszcze nie było.</p>
      </div>
    )
  }
  return (
    <div className="panel">
      <h3>{title}</h3>
      <p>
        {formatDateTime(run.startedAt)} · {TRIGGER_LABELS[run.trigger]} · <strong>{RUN_STATUS_LABELS[run.status]}</strong>
      </p>
      <p className="muted">
        {sourceText('wyzwania Garmin', run.badgeStatus)} · {sourceText('wirtualne', run.virtualStatus)} ·{' '}
        {sourceText('tygodniowe', run.adHocStatus)}
      </p>
      {run.challenges !== null && (
        <p className="muted">
          {run.challenges} wyzwań, {run.snapshots ?? 0} odczytów
        </p>
      )}
      {run.errorCode && <p className="notice notice--bad">{ERROR_LABELS[run.errorCode] ?? run.errorCode}</p>}
    </div>
  )
}

function Content({ sync, reload }: Readonly<{ sync: SyncState; reload: () => void }>) {
  const [busy, setBusy] = useState(false)
  const [feedback, setFeedback] = useState<Feedback>(null)

  async function run() {
    setBusy(true)
    setFeedback(null)
    try {
      const outcome = await startSync()
      setFeedback(feedbackFor(outcome))
      reload()
    } catch (reason) {
      setFeedback({ tone: 'bad', text: `Nie udało się uruchomić synchronizacji (${(reason as Error).message}).` })
    } finally {
      setBusy(false)
    }
  }

  const { garmin } = sync
  return (
    <>
      <div className={`panel panel--${garmin.state === 'READY' ? 'good' : 'bad'}`}>
        <h3>Połączenie z Garminem</h3>
        <p>
          <strong>{sync.loginNeeded ? 'Wymagane ponowne logowanie' : 'Połączono'}</strong>
          {garmin.reason && ` — ${garmin.reason}`}
        </p>
        {garmin.refreshedAt && <p className="muted">Tokeny odświeżone: {formatDateTime(garmin.refreshedAt)}</p>}
        {garmin.refreshExpiresAt && <p className="muted">Odświeżanie ważne do: {formatDateTime(garmin.refreshExpiresAt)}</p>}
        {sync.stale && <p className="notice notice--warn">Dane wyzwań nie były czytane od ponad 18 godzin.</p>}
      </div>
      <Run title="Ostatnia synchronizacja" run={sync.lastRun} />
      <Run title="Ostatnia udana (wyzwania Garmin)" run={sync.lastSuccessfulRun} />
      <div className="panel">
        <button type="button" className="button button--primary" disabled={busy || sync.running} onClick={run}>
          {sync.running ? 'Synchronizacja trwa…' : 'Synchronizuj teraz'}
        </button>
        {feedback && (
          <output className={`notice notice--${feedback.tone}`}>{feedback.text}</output>
        )}
      </div>
    </>
  )
}

function feedbackFor(outcome: Awaited<ReturnType<typeof startSync>>): Feedback {
  switch (outcome.kind) {
    case 'STARTED':
      return { tone: 'good', text: 'Synchronizacja ruszyła w tle. Odśwież stan za chwilę.' }
    case 'RUNNING':
      return { tone: 'warn', text: 'Synchronizacja już trwa — poczekaj na jej koniec.' }
    case 'TOO_SOON':
      return {
        tone: 'warn',
        text:
          outcome.retryAfterSeconds === null
            ? 'Poprzednia synchronizacja była przed chwilą — spróbuj za kilka minut.'
            : `Poprzednia synchronizacja była przed chwilą — spróbuj za ${formatRetry(outcome.retryAfterSeconds)}.`,
      }
  }
}

/** The state is owned by the application, so the banner over every view follows what is refreshed here. */
export function SyncView({ state }: Readonly<{ state: Loaded<SyncState> }>) {
  return (
    <section>
      <header className="page-head">
        <h1>Garmin i synchronizacja</h1>
        <button type="button" className="button" onClick={state.reload}>
          Odśwież
        </button>
      </header>
      <Async state={state}>{(sync) => <Content sync={sync} reload={state.reload} />}</Async>
    </section>
  )
}
