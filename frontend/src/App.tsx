import { useEffect, useState } from 'react'
import { api } from './api/client.ts'
import type { AvailableChallenges, SyncState } from './api/types.ts'
import { Logo } from './components/Logo.tsx'
import { SyncBanner } from './components/SyncBanner.tsx'
import { ToastProvider } from './components/Toasts.tsx'
import { links, useRoute } from './router.ts'
import type { Route } from './router.ts'
import type { Loaded } from './useAsync.ts'
import { DataVersion, useAsync } from './useAsync.ts'
import { useRefreshTick } from './useRefreshTick.ts'
import { AvailableView } from './views/AvailableView.tsx'
import { BadgesView } from './views/BadgesView.tsx'
import { ChallengesView } from './views/ChallengesView.tsx'
import { DayView } from './views/DayView.tsx'
import { HistoryView } from './views/HistoryView.tsx'
import { SyncView } from './views/SyncView.tsx'

const MENU: { name: Route['name']; label: string; href: string }[] = [
  { name: 'challenges', label: 'Wyzwania', href: links.challenges() },
  { name: 'day', label: 'Dziś i wczoraj', href: links.day('today') },
  { name: 'available', label: 'Nowe wyzwania', href: links.available },
  { name: 'badges', label: 'Serie i odznaki', href: links.badges },
  { name: 'sync', label: 'Garmin i synchronizacja', href: links.sync },
]

function Page({
  route,
  sync,
  available,
}: Readonly<{ route: Route; sync: Loaded<SyncState>; available: Loaded<AvailableChallenges> }>) {
  switch (route.name) {
    case 'challenges':
      return <ChallengesView month={route.month} sync={sync.data} />
    case 'day':
      return <DayView day={route.day} />
    case 'available':
      return <AvailableView state={available} />
    case 'badges':
      return <BadgesView />
    case 'history':
      return <HistoryView id={route.id} />
    case 'sync':
      return <SyncView state={sync} />
  }
}

function activeMenu(route: Route): Route['name'] {
  return route.name === 'history' ? 'challenges' : route.name
}

/** Counts the answers about the synchronisation after the first one: the views load again with each of them. */
function useDataVersion(state: SyncState | null): number {
  const [seen, setSeen] = useState({ state, version: 0 })
  if (state !== null && state !== seen.state) {
    setSeen({ state, version: seen.state === null ? 0 : seen.version + 1 })
  }
  return seen.version
}

function App() {
  const route = useRoute()
  const status = useAsync(() => api.status(), 'status')
  const sync = useAsync(() => api.syncState(), 'sync')
  const available = useAsync(() => api.availableChallenges(), 'available')
  const version = useDataVersion(sync.data)
  const tick = useRefreshTick()
  const waiting = available.data?.available.length ?? 0
  const reloadSync = sync.reload
  const reloadStatus = status.reload
  const reloadAvailable = available.reload
  useEffect(() => {
    if (tick > 0) {
      void reloadSync()
      void reloadStatus()
      void reloadAvailable()
    }
  }, [tick, reloadSync, reloadStatus, reloadAvailable])
  return (
    <ToastProvider>
      <div className="shell">
        <aside className="sidebar">
          <Logo />
          <nav aria-label="Widoki">
            {MENU.map((item) => (
              <a key={item.name} href={item.href} aria-current={item.name === activeMenu(route) ? 'page' : undefined}>
                {item.label}
                {item.name === 'available' && waiting > 0 && <span className="menu-count">{waiting}</span>}
              </a>
            ))}
          </nav>
          {status.data && <p className="version muted">wersja {status.data.version}</p>}
        </aside>
        <main className="content">
          <SyncBanner data={sync.data} />
          <DataVersion value={version}>
            <Page route={route} sync={sync} available={available} />
          </DataVersion>
        </main>
      </div>
    </ToastProvider>
  )
}

export default App
