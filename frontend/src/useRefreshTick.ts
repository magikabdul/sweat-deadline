import { useEffect, useState } from 'react'

/** How often a visible page loads its data again. The calls go to our own backend only, never to Garmin. */
export const REFRESH_MS = 60_000

/** `focus` and `visibilitychange` come together when the tab is shown again: only the first one counts. */
const SAME_RETURN_MS = 1_000

/**
 * Counts the moments to load the data again: every minute while the tab is visible, and at once when the owner
 * returns to it. A hidden tab asks for nothing.
 */
export function useRefreshTick(): number {
  const [tick, setTick] = useState(0)
  useEffect(() => {
    let last = Date.now()
    const refresh = () => {
      if (document.visibilityState === 'visible' && Date.now() - last >= SAME_RETURN_MS) {
        last = Date.now()
        setTick((value) => value + 1)
      }
    }
    const timer = setInterval(refresh, REFRESH_MS)
    document.addEventListener('visibilitychange', refresh)
    window.addEventListener('focus', refresh)
    return () => {
      clearInterval(timer)
      document.removeEventListener('visibilitychange', refresh)
      window.removeEventListener('focus', refresh)
    }
  }, [])
  return tick
}
