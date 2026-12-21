import { api } from '../api/client.ts'
import type { ChallengeHistory, ChallengeView, DayProgress } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import { PaceChip } from '../components/PaceChip.tsx'
import { ProgressRing } from '../components/ProgressRing.tsx'
import { ProgressChart } from '../components/ProgressChart.tsx'
import { challengeName } from '../format/names.ts'
import { describeDelta, QUALITY_LABELS } from '../format/labels.ts'
import { forecastLine, isLost } from '../format/forecast.ts'
import { formatDay, formatDayShort } from '../format/time.ts'
import { formatValue } from '../format/units.ts'
import { links } from '../router.ts'
import { useAsync } from '../useAsync.ts'

function Row({ day, history }: Readonly<{ day: DayProgress; history: ChallengeHistory }>) {
  const { unit, unitId } = history.challenge
  const delta = describeDelta(day, history.challenge)
  return (
    <tr>
      <td>{formatDayShort(day.date)}</td>
      <td className="num">{day.progress === null ? '—' : formatValue(day.progress, unit, unitId)}</td>
      <td className={delta.exact ? 'num' : 'num delta--estimate'} title={delta.note ?? undefined}>
        {delta.text}
      </td>
      <td className="muted">{QUALITY_LABELS[day.quality]}</td>
    </tr>
  )
}

function Tile({ label, value }: Readonly<{ label: string; value: string }>) {
  return (
    <li className="tile">
      <span className="muted">{label}</span>
      <strong>{value}</strong>
    </li>
  )
}

function Tiles({ challenge }: Readonly<{ challenge: ChallengeView }>) {
  const { unit, unitId, pace, goal, progress } = challenge
  const show = (value: number | null) => (value === null ? '—' : formatValue(value, unit, unitId))
  const daysLeft = pace.daysLeft === null ? '—' : String(pace.daysLeft)
  const { standing } = challenge
  if (standing) {
    return (
      <ul className="tiles">
        <Tile label="Stan" value={show(progress)} />
        <Tile label="Miejsce" value={`${standing.rank}.`} />
        <Tile label={standing.onPodium ? 'Przewaga' : 'Do podium'} value={show(standing.gap)} />
        {challenge.phase === 'ENDED' ? (
          <Tile label="Wynik" value={standing.finalAt ? 'końcowy' : 'nieostateczny'} />
        ) : (
          <Tile label="Dni do końca" value={daysLeft} />
        )}
      </ul>
    )
  }
  return (
    <ul className="tiles">
      <Tile label="Stan" value={show(progress)} />
      <Tile label="Cel" value={show(goal)} />
      <Tile label="Zostało" value={show(pace.remaining)} />
      <Tile label="Potrzeba dziennie" value={show(pace.requiredPerDay)} />
      <Tile label="Dni do końca" value={daysLeft} />
    </ul>
  )
}

function Content({ history }: Readonly<{ history: ChallengeHistory }>) {
  const { challenge, days } = history
  const { unit, unitId } = challenge
  const newestFirst = [...days].reverse()
  const forecast = forecastLine(challenge)
  return (
    <>
      <div className="hero">
        <ProgressRing challenge={challenge} size={112} />
        <div>
          <p className="hero__title">{challengeName(challenge)}</p>
          <p className="muted">
            {challenge.startDate && challenge.endDate
              ? `${formatDay(challenge.startDate)} – ${formatDay(challenge.endDate)}`
              : 'Wyzwanie bez dat'}
          </p>
          <PaceChip status={challenge.pace.status} standing={challenge.standing} lost={isLost(challenge)} />
          {forecast && <p className={`card__forecast card__forecast--${forecast.tone}`}>{forecast.text}</p>}
        </div>
      </div>
      <Tiles challenge={challenge} />
      {days.length === 0 ? (
        <p className="muted">Jeszcze nie ma żadnego odczytu tego wyzwania.</p>
      ) : (
        <>
          <ProgressChart days={days} goal={challenge.goal} unit={unit} unitId={unitId} />
          <table className="table">
            <thead>
              <tr>
                <th>Dzień</th>
                <th className="num">Stan</th>
                <th className="num">Zmiana</th>
                <th>Jakość danych</th>
              </tr>
            </thead>
            <tbody>
              {newestFirst.map((day) => (
                <Row key={day.date} day={day} history={history} />
              ))}
            </tbody>
          </table>
        </>
      )}
    </>
  )
}

export function HistoryView({ id }: Readonly<{ id: number }>) {
  const state = useAsync(() => api.history(id), String(id))
  return (
    <section>
      <a className="back" href={links.challenges()}>
        ← Wyzwania
      </a>
      <header className="page-head">
        <h1>Historia wyzwania</h1>
      </header>
      <Async state={state}>{(history) => <Content history={history} />}</Async>
    </section>
  )
}
