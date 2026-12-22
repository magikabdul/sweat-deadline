import { useEffect, useState } from 'react'

export type Route =
  | { name: 'challenges'; month: string | null }
  | { name: 'day'; day: 'today' | 'yesterday' }
  | { name: 'available' }
  | { name: 'badges' }
  | { name: 'history'; id: number }
  | { name: 'sync' }

const HISTORY = /^\/wyzwanie\/(\d+)$/
const MONTH = /^\/miesiac\/(\d{4}-\d{2})$/

export function parseRoute(hash: string): Route {
  const path = hash.replace(/^#/, '') || '/'
  const history = HISTORY.exec(path)
  const month = MONTH.exec(path)
  switch (true) {
    case history !== null:
      return { name: 'history', id: Number(history[1]) }
    case month !== null:
      return { name: 'challenges', month: month[1] }
    case path === '/wczoraj':
      return { name: 'day', day: 'yesterday' }
    case path === '/dzis':
      return { name: 'day', day: 'today' }
    case path === '/nowe':
      return { name: 'available' }
    case path === '/serie':
      return { name: 'badges' }
    case path === '/garmin':
      return { name: 'sync' }
    default:
      return { name: 'challenges', month: null }
  }
}

export const links = {
  challenges: (month?: string) => (month ? `#/miesiac/${month}` : '#/'),
  day: (day: 'today' | 'yesterday') => (day === 'today' ? '#/dzis' : '#/wczoraj'),
  available: '#/nowe',
  badges: '#/serie',
  history: (id: number) => `#/wyzwanie/${id}`,
  sync: '#/garmin',
}

export function useRoute(): Route {
  const [hash, setHash] = useState(() => window.location.hash)
  useEffect(() => {
    const listener = () => setHash(window.location.hash)
    window.addEventListener('hashchange', listener)
    return () => window.removeEventListener('hashchange', listener)
  }, [])
  return parseRoute(hash)
}
