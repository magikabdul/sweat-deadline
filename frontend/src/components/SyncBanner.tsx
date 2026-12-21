import type { SyncState } from '../api/types.ts'
import { affectsLists, problemText, problemTone } from '../format/problems.ts'
import { links } from '../router.ts'

/** A banner over every view when the data cannot be trusted to be fresh: one per Garmin source that stopped working. */
export function SyncBanner({ data }: Readonly<{ data: SyncState | null }>) {
  if (!data) {
    return null
  }
  const staleBanner = data.stale && !data.problems.some(affectsLists)
  if (data.problems.length > 0 || staleBanner) {
    return (
      <>
        {data.problems.map((problem) => (
          <div key={problem.source ?? 'ALL'} className={`banner banner--${problemTone(problem)}`} role="alert">
            {problemText(problem, data.syncBackoffUntil)} <a href={links.sync}>Szczegóły</a>
          </div>
        ))}
        {staleBanner && (
          <div className="banner banner--warn" role="alert">
            Dane wyzwań są nieświeże (brak odczytu od ponad 18 godzin). <a href={links.sync}>Szczegóły</a>
          </div>
        )}
      </>
    )
  }
  return null
}
