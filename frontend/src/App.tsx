import { useEffect, useState } from 'react'
import { api } from './api/client.ts'
import type { SyncState } from './api/types.ts'
import { Logo } from './components/Logo.tsx'
import { SyncBanner } from './components/SyncBanner.tsx'
import { ToastProvider } from './components/Toasts.tsx'
import { links, useRoute } from './router.ts'
import type { Route } from './router.ts'
import type { Loaded } from './useAsync.ts'
import { DataVersion, useAsync } from './useAsync.ts'
import { ChallengesView } from './views/ChallengesView.tsx'
import { DayView } from './views/DayView.tsx'
import { HistoryView } from './views/HistoryView.tsx'
import { SyncView } from './views/SyncView.tsx'

const MENU: { name: Route['name']; label: string; href: string }[] = [
  { name: 'challenges', label: 'Wyzwania', href: links.challenges() },
  { name: 'day', label: 'Dziś i wczoraj', href: links.day('today') },
  { name: 'sync', label: 'Garmin i synchronizacja', href: links.sync },
]

function Page({ route, sync }: Readonly<{ route: Route; sync: Loaded<SyncState> }>) {
  switch (route.name) {
    case 'challenges':
      return <ChallengesView month={route.month} sync={sync.data} />
    case 'day':
      return <DayView day={route.day} />
    case 'history':
      return <HistoryView id={route.id} />
    case 'sync':
      return <SyncView state={sync} />
  }
}

function activeMenu(route: Route): Route['name'] {
  return route.name === 'history' ? 'challenges' : route.name
}

/** How often an open page asks whether the backend has read something new. */
const STATE_POLL_MS = 60_000

/** Counts the successful synchronisations seen since the page was opened. */
function useDataVersion(runId: number | undefined): number {
  const [seen, setSeen] = useState<{ runId: number | undefined; version: number }>({ runId, version: 0 })
  if (runId !== undefined && runId !== seen.runId) {
    setSeen({ runId, version: seen.runId === undefined ? 0 : seen.version + 1 })
  }
  return seen.version
}

function App() {
  const route = useRoute()
  const status = useAsync(() => api.status(), 'status')
  const sync = useAsync(() => api.syncState(), 'sync')
  // 0 stands for "no successful run yet", so that the very first one reloads the views too
  const version = useDataVersion(sync.data ? (sync.data.lastSuccessfulRun?.id ?? 0) : undefined)
  const reloadSync = sync.reload
  useEffect(() => {
    const timer = setInterval(reloadSync, STATE_POLL_MS)
    return () => clearInterval(timer)
  }, [reloadSync])
  return (
    <ToastProvider>
      <div className="shell">
        <aside className="sidebar">
          <Logo />
          <nav aria-label="Widoki">
            {MENU.map((item) => (
              <a key={item.name} href={item.href} aria-current={item.name === activeMenu(route) ? 'page' : undefined}>
                {item.label}
              </a>
            ))}
          </nav>
          {status.data && <p className="version muted">wersja {status.data.version}</p>}
        </aside>
        <main className="content">
          <SyncBanner data={sync.data} />
          <DataVersion value={version}>
            <Page route={route} sync={sync} />
          </DataVersion>
        </main>
      </div>
    </ToastProvider>
  )
}

export default App
