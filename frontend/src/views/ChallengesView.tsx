import { api } from '../api/client.ts'
import type { ChallengeView, PaceStatus, Standing, SyncState } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import { PaceChip } from '../components/PaceChip.tsx'
import { ProgressRing } from '../components/ProgressRing.tsx'
import { ProgressBar } from '../components/ProgressBar.tsx'
import { SOURCE_LABELS } from '../format/labels.ts'
import { forecastLine, isLost } from '../format/forecast.ts'
import { challengeName } from '../format/names.ts'
import { formatDayShort, formatMonth, formatSince, monthOf, shiftMonth, warsawToday } from '../format/time.ts'
import { formatRankGap, formatValue, share } from '../format/units.ts'
import { links } from '../router.ts'
import { useAsync } from '../useAsync.ts'

function expectedPercent(challenge: ChallengeView): number | null {
  const { goal, pace } = challenge
  return goal && pace.expectedByToday !== null ? (pace.expectedByToday / goal) * 100 : null
}

function period(challenge: ChallengeView): string {
  const { startDate, endDate } = challenge
  return startDate && endDate ? `${formatDayShort(startDate)} – ${formatDayShort(endDate)}` : 'bez dat'
}

function remainingText(challenge: ChallengeView): string | null {
  const { pace, unit, unitId } = challenge
  const needed = pace.status === 'BEHIND' || pace.status === 'ON_TRACK'
  if (!needed || pace.requiredPerDay === null || pace.daysLeft === null) {
    return null
  }
  return `Zostało ${formatValue(pace.remaining ?? 0, unit, unitId)} w ${pace.daysLeft} dni — ${formatValue(pace.requiredPerDay, unit, unitId)} dziennie`
}

function amountText(challenge: ChallengeView): string {
  const { progress, goal, unit, unitId, kind, earned } = challenge
  if (kind === 'ONE_TIME') {
    return earned ? 'zdobyte' : 'jednorazowe, jeszcze niezdobyte'
  }
  const done = formatValue(progress ?? 0, unit, unitId)
  return goal === null ? done : `${done} z ${formatValue(goal, unit, unitId)}`
}

/** Garmin settles an ended week the next day; until then the place is only the one of the last read. */
function daysText({ phase, pace, standing }: ChallengeView): string {
  if (phase === 'ENDED') {
    return standing?.finalAt ? ' · wynik końcowy' : ' · stan z ostatniego odczytu, wynik jeszcze nieostateczny'
  }
  if (pace.daysLeft === null) {
    return ''
  }
  return pace.daysLeft === 1 ? ' · ostatni dzień!' : ` · ${pace.daysLeft} dni`
}

/** Place, steps and the way to the podium; the week's step level is no goal, so there is no percentage of it. */
function RankingBody({ challenge }: Readonly<{ challenge: ChallengeView & { standing: Standing } }>) {
  const { standing, progress, unit, unitId, pace } = challenge
  return (
    <>
      <p className="card__amount">
        {standing.rank}. miejsce · {formatValue(progress ?? 0, unit, unitId)}
      </p>
      {!standing.onPodium && standing.rivalSteps !== null && (
        <>
          <ProgressBar
            percent={share(progress, standing.rivalSteps) * 100}
            status={pace.status}
            label={`Do podium: ${challengeName(challenge)}`}
          />
          <p className="card__meta muted">3. miejsce: {formatValue(standing.rivalSteps, unit, unitId)}</p>
        </>
      )}
      <p className="card__hint">
        {formatRankGap(standing, unit, unitId, challenge.phase === 'ENDED')}
        {daysText(challenge)}
      </p>
    </>
  )
}

function PaceBody({ challenge }: Readonly<{ challenge: ChallengeView }>) {
  const remaining = remainingText(challenge)
  const forecast = forecastLine(challenge)
  return (
    <>
      <p className="card__amount">
        {amountText(challenge)}
        {challenge.percent !== null && <span className="muted"> · {Math.round(challenge.percent)}%</span>}
      </p>
      {challenge.kind === 'CUMULATIVE' && challenge.goal !== null && (
        <ProgressBar
          percent={challenge.percent ?? (challenge.earned ? 100 : null)}
          status={isLost(challenge) ? 'NOT_APPLICABLE' : challenge.pace.status}
          expectedPercent={expectedPercent(challenge)}
          label={`Postęp: ${challengeName(challenge)}`}
        />
      )}
      {remaining && <p className="card__hint">{remaining}</p>}
      {forecast && <p className={`card__forecast card__forecast--${forecast.tone}`}>{forecast.text}</p>}
    </>
  )
}

function ChallengeCard({ challenge }: Readonly<{ challenge: ChallengeView }>) {
  const name = challengeName(challenge)
  return (
    <li className="card">
      <ProgressRing challenge={challenge} size={48} />
      <div className="card__body">
        <div className="card__head">
          <a className="card__title" href={links.history(challenge.id)}>
            {name}
          </a>
          <PaceChip status={challenge.pace.status} standing={challenge.standing} lost={isLost(challenge)} />
        </div>
        {challenge.standing ? (
          <RankingBody challenge={{ ...challenge, standing: challenge.standing }} />
        ) : (
          <PaceBody challenge={challenge} />
        )}
        <p className="card__meta muted">
          {SOURCE_LABELS[challenge.source]} · {period(challenge)}
          {challenge.phase === 'LEFT' && ' · opuszczone'}
        </p>
      </div>
    </li>
  )
}

type Group = { title: string; tone: string; contains: (challenge: ChallengeView) => boolean }

const inStatuses = (...statuses: PaceStatus[]) => (challenge: ChallengeView) =>
  !isLost(challenge) && statuses.includes(challenge.pace.status)

/** In the order of what the owner can act on; a goal called unrealistic has its own group: nothing is left to catch up. */
const GROUPS: Group[] = [
  { title: 'Na dobrej drodze', tone: 'good', contains: inStatuses('ON_TRACK') },
  { title: 'Do nadrobienia', tone: 'warn', contains: inStatuses('BEHIND', 'MISSED') },
  { title: 'Pozostałe', tone: 'muted', contains: inStatuses('UPCOMING', 'NOT_APPLICABLE') },
  { title: 'Nierealne', tone: 'muted', contains: isLost },
  { title: 'Zaliczone', tone: 'good', contains: inStatuses('DONE') },
]

function LastSync({ sync }: Readonly<{ sync: SyncState }>) {
  const read = sync.lastSuccessfulRun
  return (
    <li className={`stat stat--${sync.stale ? 'warn' : 'muted'}`}>
      <strong>{read ? formatSince(read.startedAt) : '—'}</strong>
      <a href={links.sync}>Ostatnia synchronizacja</a>
      <span className="muted stat__note">
        {sync.watchUploadedAt ? `dane z zegarka z ${formatSince(sync.watchUploadedAt)}` : 'czas danych z zegarka nieznany'}
      </span>
    </li>
  )
}

type OverviewProps = Readonly<{ challenges: ChallengeView[]; sync: SyncState | null }>

function Overview({ challenges, sync }: OverviewProps) {
  return (
    <ul className="stats">
      {GROUPS.map((group) => {
        const count = challenges.filter(group.contains).length
        return (
          <li key={group.title} className={`stat stat--${group.tone}`}>
            <strong>{count}</strong>
            <span>{group.title}</span>
          </li>
        )
      })}
      {sync && <LastSync sync={sync} />}
    </ul>
  )
}

function Groups({ challenges, sync }: OverviewProps) {
  return (
    <>
      <Overview challenges={challenges} sync={sync} />
      {GROUPS.map((group) => {
        const members = challenges.filter(group.contains)
        return (
          members.length > 0 && (
            <section key={group.title} aria-label={group.title}>
              <h2 className="group-title">
                {group.title} <span className="muted">{members.length}</span>
              </h2>
              <ul className="cards">
                {members.map((challenge) => (
                  <ChallengeCard key={challenge.id} challenge={challenge} />
                ))}
              </ul>
            </section>
          )
        )
      })}
    </>
  )
}

type Props = Readonly<{ month: string | null; sync?: SyncState | null }>

export function ChallengesView({ month, sync = null }: Props) {
  const selected = month ?? monthOf(warsawToday())
  const state = useAsync(() => api.challenges(selected), selected)
  return (
    <section>
      <header className="page-head">
        <h1>Wyzwania</h1>
        <nav className="month-picker" aria-label="Wybór miesiąca">
          <a className="button" href={links.challenges(shiftMonth(selected, -1))} aria-label="Poprzedni miesiąc">
            ‹
          </a>
          <strong>{formatMonth(selected)}</strong>
          <a className="button" href={links.challenges(shiftMonth(selected, 1))} aria-label="Następny miesiąc">
            ›
          </a>
        </nav>
      </header>
      <Async state={state}>
        {(challenges) =>
          challenges.length === 0 ? (
            <p className="muted">Brak wyzwań w tym miesiącu.</p>
          ) : (
            <Groups challenges={challenges} sync={sync} />
          )
        }
      </Async>
    </section>
  )
}
