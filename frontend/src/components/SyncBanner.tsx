import { api } from '../api/client.ts'
import { links } from '../router.ts'
import { useAsync } from '../useAsync.ts'

/** A banner over every view when the data cannot be trusted to be fresh. */
export function SyncBanner() {
  const { data } = useAsync(() => api.syncState(), 'banner')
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
