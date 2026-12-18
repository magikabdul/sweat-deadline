import type { SyncState } from '../api/types.ts'
import { links } from '../router.ts'

/** A banner over every view when the data cannot be trusted to be fresh. */
export function SyncBanner({ data }: Readonly<{ data: SyncState | null }>) {
  if (!data) {
    return null
  }
  if (data.loginNeeded) {
    return (
      <div className="banner banner--bad" role="alert">
        Wymagane ponowne logowanie do Garmina — dane przestały się odświeżać. <a href={links.sync}>Szczegóły</a>
      </div>
    )
  }
  if (data.stale) {
    return (
      <div className="banner banner--warn" role="alert">
        Dane wyzwań są nieświeże (brak odczytu od ponad 18 godzin). <a href={links.sync}>Szczegóły</a>
      </div>
    )
  }
  return null
}
