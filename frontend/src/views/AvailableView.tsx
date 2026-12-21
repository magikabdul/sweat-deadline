import type { ReactElement } from 'react'
import { api } from '../api/client.ts'
import type { AvailableChallenge, AvailableChallenges } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import { useToast } from '../components/toastContext.ts'
import { challengeIcon, challengeName } from '../format/names.ts'
import { formatDayShort } from '../format/time.ts'
import { formatValue } from '../format/units.ts'
import type { Loaded } from '../useAsync.ts'

function days(count: number): string {
  return count === 1 ? '1 dzień' : `${count} dni`
}

function period(challenge: AvailableChallenge): string {
  const { startDate, endDate } = challenge
  return startDate && endDate ? `${formatDayShort(startDate)} – ${formatDayShort(endDate)}` : 'bez dat'
}

function goalText(challenge: AvailableChallenge): string {
  return challenge.goal === null ? 'jednorazowe' : `Cel: ${formatValue(challenge.goal, challenge.unit, challenge.unitId)}`
}

/** What waiting has cost: the pace joining today needs against the one the challenge asked for at its start. */
function runningText(challenge: AvailableChallenge): string {
  const running = challenge.daysRunning === 0 ? 'Zaczyna się dziś' : `Trwa od ${days(challenge.daysRunning ?? 0)}`
  return challenge.daysLeft === null ? running : `${running} · zostało ${days(challenge.daysLeft)}`
}

function paceText(challenge: AvailableChallenge): string | null {
  const { requiredPerDay, plannedPerDay, unit, unitId, daysRunning } = challenge
  if (requiredPerDay === null || plannedPerDay === null || !daysRunning) {
    return null
  }
  return `Dołączając dziś: ${formatValue(requiredPerDay, unit, unitId)} dziennie (na starcie: ${formatValue(plannedPerDay, unit, unitId)})`
}

function whenText(challenge: AvailableChallenge): string {
  return challenge.phase === 'UPCOMING' ? `Start za ${days(challenge.daysToStart ?? 0)}` : runningText(challenge)
}

type Action = Readonly<{ label: string; onClick: () => void }>

function Card({ challenge, action }: Readonly<{ challenge: AvailableChallenge; action: Action }>) {
  const pace = paceText(challenge)
  return (
    <li className="card">
      <span className="card__icon" aria-hidden="true">
        {challengeIcon(challenge)}
      </span>
      <div className="card__body">
        <p className="card__title">{challengeName(challenge)}</p>
        <p className="card__amount">
          {goalText(challenge)}
          <span className="muted"> · {period(challenge)}</span>
        </p>
        <p className="card__hint">{whenText(challenge)}</p>
        {pace && <p className="card__forecast card__forecast--warn">{pace}</p>}
        <button type="button" className="button button--small" onClick={action.onClick}>
          {action.label}
        </button>
      </div>
    </li>
  )
}

function Group({ title, note, cards }: Readonly<{ title: string; note?: string; cards: ReactElement[] }>) {
  return (
    cards.length > 0 && (
      <section aria-label={title}>
        <h2 className="group-title">
          {title} <span className="muted">{cards.length}</span>
        </h2>
        {note && <p className="muted">{note}</p>}
        <ul className="cards">{cards}</ul>
      </section>
    )
  )
}

function Content({ data, reload }: Readonly<{ data: AvailableChallenges; reload: Loaded<AvailableChallenges>['reload'] }>) {
  const toast = useToast()

  async function change(challenge: AvailableChallenge, hide: boolean) {
    try {
      await (hide ? api.hideAvailable(challenge.id) : api.restoreAvailable(challenge.id))
      const name = challengeName(challenge)
      toast.show(
        hide
          ? { tone: 'info', text: `Ukryto „${name}”. Nie wróci ani w aplikacji, ani w e-mailu.` }
          : { tone: 'good', text: `Przywrócono „${name}”.` },
      )
      await reload()
    } catch (error) {
      toast.show({ tone: 'bad', text: `Nie udało się zmienić wyzwania (${(error as Error).message}).` })
    }
  }

  const card = (challenge: AvailableChallenge, hide: boolean) => (
    <Card
      key={challenge.id}
      challenge={challenge}
      action={{ label: hide ? 'Nie interesuje mnie' : 'Przywróć', onClick: () => void change(challenge, hide) }}
    />
  )
  const running = data.available.filter((challenge) => challenge.phase === 'RUNNING')
  const upcoming = data.available.filter((challenge) => challenge.phase === 'UPCOMING')
  return (
    <>
      {data.available.length === 0 && <p className="muted">Brak nowych wyzwań do dołączenia.</p>}
      <Group
        title="Już trwają"
        note="Każdy dzień zwłoki podnosi potrzebne tempo."
        cards={running.map((challenge) => card(challenge, true))}
      />
      <Group title="Startują wkrótce" cards={upcoming.map((challenge) => card(challenge, true))} />
      {data.hidden.length > 0 && (
        <details className="hidden-list">
          <summary>Ukryte ({data.hidden.length})</summary>
          <ul className="cards">{data.hidden.map((challenge) => card(challenge, false))}</ul>
        </details>
      )}
    </>
  )
}

export function AvailableView({ state }: Readonly<{ state: Loaded<AvailableChallenges> }>) {
  return (
    <section>
      <header className="page-head">
        <h1>Nowe wyzwania</h1>
      </header>
      <p className="muted">
        Wyzwania dostępne w Garmin Connect, do których jeszcze nie dołączyłeś. Dołączasz w Garmin Connect — aplikacja
        tylko czyta.
      </p>
      <Async state={state}>{(data) => <Content data={data} reload={state.reload} />}</Async>
    </section>
  )
}
