import { api } from '../api/client.ts'
import type { ChallengeView, DayChanges, DayEntry, SyncRunView } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import { challengeName } from '../format/names.ts'
import { describeDelta, RUN_STATUS_LABELS, TRIGGER_LABELS } from '../format/labels.ts'
import { formatTime, formatWeekdayDay } from '../format/time.ts'
import { links } from '../router.ts'
import { useAsync } from '../useAsync.ts'

function Entry({ entry }: Readonly<{ entry: DayEntry }>) {
  const delta = describeDelta(entry.progress, entry.challenge)
  return (
    <li className={`row row--${delta.exact ? 'exact' : 'estimate'}`}>
      <div>
        <a href={links.history(entry.challenge.id)}>{challengeName(entry.challenge)}</a>
        {delta.note && <p className="muted row__note">{delta.note}</p>}
      </div>
      <strong className={delta.exact ? 'delta' : 'delta delta--estimate'}>{delta.text}</strong>
    </li>
  )
}

function Names({ title, challenges }: Readonly<{ title: string; challenges: ChallengeView[] }>) {
  if (challenges.length === 0) {
    return null
  }
  return (
    <div className="event">
      <h3>{title}</h3>
      <ul>
        {challenges.map((challenge) => (
          <li key={challenge.id}>
            <a href={links.history(challenge.id)}>{challengeName(challenge)}</a>
          </li>
        ))}
      </ul>
    </div>
  )
}

function runText(run: SyncRunView): string {
  const errors = run.errorCode ? ` (${run.errorCode})` : ''
  return `${formatTime(run.startedAt)} · ${TRIGGER_LABELS[run.trigger]} · ${RUN_STATUS_LABELS[run.status]}${errors}`
}

function DayContent({ changes }: Readonly<{ changes: DayChanges }>) {
  const failed = changes.syncRuns.filter((run) => run.status === 'FAILED' || run.status === 'PARTIAL')
  const moved = changes.challenges.filter((entry) => entry.progress.quality !== 'NO_DATA')
  const gaps = changes.challenges.filter((entry) => entry.progress.quality === 'NO_DATA')
  return (
    <>
      <p className="muted">{formatWeekdayDay(changes.date)}</p>
      {failed.length > 0 && (
        <div className="notice notice--warn">Nie wszystkie synchronizacje tego dnia się udały — liczby poniżej mogą być niepełne.</div>
      )}
      <Names title="Zdobyte" challenges={changes.earned} />
      <Names title="Dołączone" challenges={changes.joined} />
      <Names title="Kończą się tego dnia" challenges={changes.ended} />
      <h2>Postęp</h2>
      {changes.challenges.length === 0 ? (
        <p className="muted">Tego dnia nie trwało żadne wyzwanie.</p>
      ) : (
        <ul className="rows">
          {moved.map((entry) => (
            <Entry key={entry.challenge.id} entry={entry} />
          ))}
          {gaps.map((entry) => (
            <Entry key={entry.challenge.id} entry={entry} />
          ))}
        </ul>
      )}
      <h2>Synchronizacje tego dnia</h2>
      {changes.syncRuns.length === 0 ? (
        <p className="muted">Brak synchronizacji.</p>
      ) : (
        <ul className="plain">
          {changes.syncRuns.map((run) => (
            <li key={run.id}>{runText(run)}</li>
          ))}
        </ul>
      )}
    </>
  )
}

export function DayView({ day }: Readonly<{ day: 'today' | 'yesterday' }>) {
  const state = useAsync(() => api.day(day), day)
  return (
    <section>
      <header className="page-head">
        <h1>{day === 'today' ? 'Dziś' : 'Wczoraj'}</h1>
        <nav className="segmented" aria-label="Dzień">
          <a href={links.day('yesterday')} aria-current={day === 'yesterday' ? 'page' : undefined}>
            Wczoraj
          </a>
          <a href={links.day('today')} aria-current={day === 'today' ? 'page' : undefined}>
            Dziś
          </a>
        </nav>
      </header>
      <Async state={state}>{(changes) => <DayContent changes={changes} />}</Async>
    </section>
  )
}
