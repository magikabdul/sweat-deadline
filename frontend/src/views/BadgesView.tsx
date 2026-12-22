import { api } from '../api/client.ts'
import type { Badge, BadgeList } from '../api/types.ts'
import { Async } from '../components/Async.tsx'
import { ProgressBar } from '../components/ProgressBar.tsx'
import { useToast } from '../components/toastContext.ts'
import { badgeAmount, badgeIcon, categoryName, earnedText } from '../format/badges.ts'
import { formatDayShort } from '../format/time.ts'
import { useAsync } from '../useAsync.ts'
import type { Loaded } from '../useAsync.ts'

type Action = Readonly<{ label: string; run: () => void }>

function details(badge: Badge): string {
  const earned = earnedText(badge)
  const waiting = badge.progress === null ? 'postęp pojawi się po śledzeniu, przy następnym odczycie' : null
  const read = badge.progressReadAt ? `odczyt: ${formatDayShort(badge.progressReadAt.slice(0, 10))}` : null
  return [earned, badge.repeatable ? 'powtarzalna' : null, waiting, read].filter(Boolean).join(' · ')
}

function Card({ badge, actions }: Readonly<{ badge: Badge; actions: Action[] }>) {
  const hint = details(badge)
  return (
    <li className="card">
      <span className="card__icon" aria-hidden="true">
        {badgeIcon(badge)}
      </span>
      <div className="card__body">
        <p className="card__title">{badge.name}</p>
        <p className="card__amount">{badgeAmount(badge)}</p>
        {badge.percent !== null && <ProgressBar percent={badge.percent} status="ON_TRACK" label={`Postęp: ${badge.name}`} />}
        {hint && <p className="card__hint">{hint}</p>}
        <div className="card__actions">
          {actions.map((action) => (
            <button key={action.label} type="button" className="button button--small" onClick={action.run}>
              {action.label}
            </button>
          ))}
        </div>
      </div>
    </li>
  )
}

function byCategory(badges: Badge[]): [string, Badge[]][] {
  const groups = new Map<string, Badge[]>()
  badges.forEach((badge) => {
    const name = categoryName(badge.categoryId)
    groups.set(name, [...(groups.get(name) ?? []), badge])
  })
  return [...groups.entries()]
}

function Section({ title, note, children }: Readonly<{ title: string; note?: string; children: React.ReactNode }>) {
  return (
    <section aria-label={title}>
      <h2 className="group-title">{title}</h2>
      {note && <p className="muted">{note}</p>}
      {children}
    </section>
  )
}

function Content({ data, reload }: Readonly<{ data: BadgeList; reload: Loaded<BadgeList>['reload'] }>) {
  const toast = useToast()

  async function change(badge: Badge, call: () => Promise<unknown>, done: string) {
    try {
      await call()
      toast.show({ tone: 'info', text: `${done}: „${badge.name}”.` })
      await reload()
    } catch (error) {
      toast.show({ tone: 'bad', text: `Nie udało się zmienić odznaki (${(error as Error).message}).` })
    }
  }

  const track = (badge: Badge): Action => ({
    label: 'Śledź',
    run: () => void change(badge, () => api.trackBadge(badge.id), 'Śledzisz'),
  })
  const untrack = (badge: Badge): Action => ({
    label: 'Przestań śledzić',
    run: () => void change(badge, () => api.untrackBadge(badge.id), 'Nie śledzisz już'),
  })
  const hide = (badge: Badge): Action => ({
    label: 'Nie interesuje mnie',
    run: () => void change(badge, () => api.hideBadge(badge.id), 'Ukryto'),
  })
  const restore = (badge: Badge): Action => ({
    label: 'Przywróć',
    run: () => void change(badge, () => api.restoreBadge(badge.id), 'Przywrócono'),
  })
  return (
    <>
      {data.tracked.length === 0 && data.candidates.length === 0 && <p className="muted">Brak serii i odznak do pokazania.</p>}
      {data.tracked.length > 0 && (
        <Section title="Śledzone" note="Te odznaki są w porannym e-mailu: do trzech najbliższych celu.">
          <ul className="cards">
            {data.tracked.map((badge) => (
              <Card key={badge.id} badge={badge} actions={[untrack(badge)]} />
            ))}
          </ul>
        </Section>
      )}
      {data.candidates.length > 0 && (
        <Section
          title="Do wyboru"
          note="Odznaki z celem i postępem. Wybierz, które śledzić; te, których nie zrobisz, ukryj."
        >
          {byCategory(data.candidates).map(([category, badges]) => (
            <div key={category}>
              <h3 className="group-subtitle">
                {category} <span className="muted">{badges.length}</span>
              </h3>
              <ul className="cards">
                {badges.map((badge) => (
                  <Card key={badge.id} badge={badge} actions={[track(badge), hide(badge)]} />
                ))}
              </ul>
            </div>
          ))}
        </Section>
      )}
      {data.hidden.length > 0 && (
        <details className="hidden-list">
          <summary>Ukryte ({data.hidden.length})</summary>
          <ul className="cards">
            {data.hidden.map((badge) => (
              <Card key={badge.id} badge={badge} actions={[restore(badge)]} />
            ))}
          </ul>
        </details>
      )}
    </>
  )
}

export function BadgesView() {
  const state = useAsync(() => api.badges(), 'badges')
  return (
    <section>
      <header className="page-head">
        <h1>Serie i odznaki</h1>
      </header>
      <p className="muted">
        Odznaki Garmin z celem, takie jak serie snu czy liczba treningów. Aplikacja czyta je raz na dobę; odznaki zdobywasz
        w Garmin Connect.
      </p>
      <Async state={state}>{(data) => <Content data={data} reload={state.reload} />}</Async>
    </section>
  )
}
