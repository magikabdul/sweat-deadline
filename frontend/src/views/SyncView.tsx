import { useState } from 'react'
import type { SyncRunView, SyncState } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import { useToast } from '../components/toastContext.ts'
import {
  ERROR_LABELS,
  RUN_STATUS_LABELS,
  SOURCE_STATUS_LABELS,
  TRIGGER_LABELS,
} from '../format/labels.ts'
import { affectsLists, problemText, problemTone } from '../format/problems.ts'
import { formatDateTime, formatSince } from '../format/time.ts'
import { runManualSync } from '../manualSync.ts'
import type { Loaded } from '../useAsync.ts'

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
        {sourceText('tygodniowe', run.adHocStatus)} · {sourceText('nowe do dołączenia', run.availableStatus)} ·{' '}
        {sourceText('serie i odznaki', run.badgeProgressStatus)}
      </p>
      {run.challenges !== null && (
        <p className="muted">
          {run.challenges} wyzwań, {run.snapshots ?? 0} odczytów, {run.changed ?? 0} zmienionych
        </p>
      )}
      {run.errorCode && <p className="notice notice--bad">{ERROR_LABELS[run.errorCode] ?? run.errorCode}</p>}
    </div>
  )
}

function Content({ sync, reload }: Readonly<{ sync: SyncState; reload: Loaded<SyncState>['reload'] }>) {
  const [busy, setBusy] = useState(false)
  const toaster = useToast()

  async function run() {
    setBusy(true)
    await runManualSync(toaster, reload)
    setBusy(false)
  }

  const { garmin } = sync
  const running = busy || sync.running
  return (
    <>
      <div className="panel">
        <button type="button" className="button button--primary" disabled={running} onClick={run}>
          {running ? 'Synchronizacja trwa…' : 'Synchronizuj teraz'}
        </button>
        <p className="muted">
          {sync.watchUploadedAt ? `Dane z zegarka z ${formatSince(sync.watchUploadedAt)}.` : 'Czas wysłania danych z zegarka nie jest znany.'}{' '}
          Aplikacja sama sprawdza zegarek co 5 minut (od 6 do 24) i pobiera wyzwania po każdym nowym wysłaniu, a poza tym co godzinę.
        </p>
        {sync.backoffUntil && (
          <p className="notice notice--warn">
            Automatyczne odświeżanie wstrzymane do {formatDateTime(sync.backoffUntil)} po błędach Garmina.
          </p>
        )}
      </div>
      <div className={`panel panel--${garmin.state === 'READY' ? 'good' : 'bad'}`}>
        <h3>Połączenie z Garminem</h3>
        <p>
          <strong>{sync.loginNeeded ? 'Wymagane ponowne logowanie' : 'Połączono'}</strong>
          {garmin.reason && ` — ${garmin.reason}`}
        </p>
        {garmin.refreshedAt && <p className="muted">Tokeny odświeżone: {formatDateTime(garmin.refreshedAt)}</p>}
        {garmin.refreshExpiresAt && <p className="muted">Odświeżanie ważne do: {formatDateTime(garmin.refreshExpiresAt)}</p>}
        {sync.problems.map((problem) => (
          <p key={problem.source ?? 'ALL'} className={`notice notice--${problemTone(problem)}`}>
            {problemText(problem, sync.syncBackoffUntil)}
          </p>
        ))}
        {sync.stale && !sync.problems.some(affectsLists) && <p className="notice notice--warn">Dane wyzwań nie były czytane od ponad 18 godzin.</p>}
      </div>
      <Run title="Ostatnia synchronizacja" run={sync.lastRun} />
      <Run title="Ostatnia udana (wyzwania Garmin)" run={sync.lastSuccessfulRun} />
    </>
  )
}

/** The state is owned by the application, so the banner over every view follows what is refreshed here. */
export function SyncView({ state }: Readonly<{ state: Loaded<SyncState> }>) {
  const toaster = useToast()

  async function refresh() {
    const error = await state.reload()
    toaster.show(
      error === null
        ? { tone: 'good', text: 'Stan synchronizacji odświeżony.' }
        : { tone: 'bad', text: `Nie udało się odświeżyć stanu (${error}).` },
    )
  }

  return (
    <section>
      <header className="page-head">
        <h1>Garmin i synchronizacja</h1>
        <button type="button" className="button" onClick={refresh}>
          Odśwież
        </button>
      </header>
      <Async state={state}>{(sync) => <Content sync={sync} reload={state.reload} />}</Async>
    </section>
  )
}
