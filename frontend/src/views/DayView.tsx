import { api } from '../api/client.ts'
import type { ChallengeView, DayChanges, DayEntry, SyncRunView } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import { ProgressRing } from '../components/ProgressRing.tsx'
import { challengeName } from '../format/names.ts'
import { describeDelta, RUN_STATUS_LABELS, TRIGGER_LABELS } from '../format/labels.ts'
import { formatTime, formatWeekdayDay } from '../format/time.ts'
import { formatValue } from '../format/units.ts'
import { links } from '../router.ts'
import { useAsync } from '../useAsync.ts'

/** Where the challenge stood at the end of that day's last reading. */
function totalText({ challenge, progress }: DayEntry): string | null {
  const { unit, unitId, goal } = challenge
  if (progress.progress === null) {
    return null
  }
  const done = formatValue(progress.progress, unit, unitId)
  return goal === null ? `Razem ${done}` : `Razem ${done} z ${formatValue(goal, unit, unitId)}`
}

function earnedBy({ earnedAt }: ChallengeView, date: string): boolean {
  return earnedAt !== null && earnedAt.slice(0, 10) <= date
}

/**
 * Whether the challenge was still waiting for progress at the end of that day. One-time challenges have no
 * progress to show; the weekly step challenge has no goal, so its step count never finishes it.
 */
function stillOpen({ challenge, progress }: DayEntry, date: string): boolean {
  const { kind, goal } = challenge
  const reached = goal !== null && (progress.progress ?? 0) >= goal
  return kind === 'CUMULATIVE' && !reached && !earnedBy(challenge, date)
}

/** The challenge as it stood on that day, for its ring: the view itself carries today's progress. */
function asOf({ challenge, progress }: DayEntry, date: string): ChallengeView {
  const { goal, pace } = challenge
  const earned = earnedBy(challenge, date)
  const percent = goal === null || progress.progress === null ? null : Math.min((progress.progress / goal) * 100, 100)
  const doneSince = !earned && pace.status === 'DONE'
  // the place is today's, so an earlier day's ring shows none
  return { ...challenge, earned, percent, standing: null, pace: { ...pace, status: doneSince ? 'ON_TRACK' : pace.status } }
}

function Entry({ entry, date }: Readonly<{ entry: DayEntry; date: string }>) {
  const delta = describeDelta(entry.progress, entry.challenge)
  const total = totalText(entry)
  return (
    <li className={`row row--${delta.exact ? 'exact' : 'estimate'}`}>
      <ProgressRing challenge={asOf(entry, date)} size={40} />
      <div className="row__body">
        <a href={links.history(entry.challenge.id)}>{challengeName(entry.challenge)}</a>
        {total && <p className="muted row__note">{total}</p>}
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

/** The newest synchronisations in sight, the earlier ones of the day folded away. */
const RUNS_IN_SIGHT = 5

function Runs({ runs }: Readonly<{ runs: SyncRunView[] }>) {
  if (runs.length === 0) {
    return <p className="muted">Brak synchronizacji.</p>
  }
  const list = (items: SyncRunView[]) => (
    <ul className="plain">
      {items.map((run) => (
        <li key={run.id}>{runText(run)}</li>
      ))}
    </ul>
  )
  const earlier = runs.slice(0, -RUNS_IN_SIGHT)
  return (
    <>
      {earlier.length > 0 && (
        <details>
          <summary className="muted">Wcześniejsze: {earlier.length}</summary>
          {list(earlier)}
        </details>
      )}
      {list(runs.slice(-RUNS_IN_SIGHT))}
    </>
  )
}

function DayContent({ changes }: Readonly<{ changes: DayChanges }>) {
  const failed = changes.syncRuns.filter((run) => run.status === 'FAILED' || run.status === 'PARTIAL')
  const open = changes.challenges.filter((entry) => stillOpen(entry, changes.date))
  const moved = open.filter((entry) => entry.progress.quality !== 'NO_DATA')
  const gaps = open.filter((entry) => entry.progress.quality === 'NO_DATA')
  return (
    <>
      <p className="muted">{formatWeekdayDay(changes.date)}</p>
      {failed.length > 0 && (
        <div className="notice notice--warn">Nie wszystkie synchronizacje tego dnia się udały — liczby poniżej mogą być niepełne.</div>
      )}
      <div className="events">
        <Names title="Zdobyte" challenges={changes.earned} />
        <Names title="Dołączone" challenges={changes.joined} />
        <Names title="Kończą się tego dnia" challenges={changes.ended} />
      </div>
      <h2>Postęp</h2>
      {open.length === 0 ? (
        <p className="muted">Tego dnia żadne wyzwanie nie czekało na postęp.</p>
      ) : (
        <ul className="rows">
          {moved.map((entry) => (
            <Entry key={entry.challenge.id} entry={entry} date={changes.date} />
          ))}
          {gaps.map((entry) => (
            <Entry key={entry.challenge.id} entry={entry} date={changes.date} />
          ))}
        </ul>
      )}
      <h2>Synchronizacje tego dnia</h2>
      <Runs runs={changes.syncRuns} />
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
