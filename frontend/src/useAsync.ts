import { useCallback, useEffect, useEffectEvent, useState } from 'react'

export type Loaded<T> = {
  data: T | null
  error: string | null
  loading: boolean
  reload: () => void
}

type Settled<T> = { key: string | null; id: string | null; data: T | null; error: string | null }

/** Loads data when `key` changes (and on `reload`); an answer for an older request is dropped. */
export function useAsync<T>(load: () => Promise<T>, key: string): Loaded<T> {
  const [settled, setSettled] = useState<Settled<T>>({ key: null, id: null, data: null, error: null })
  const [tick, setTick] = useState(0)
  const id = `${key}#${tick}`
  const start = useEffectEvent(load)

  useEffect(() => {
    let current = true
    start()
      .then((data) => current && setSettled({ key, id, data, error: null }))
      .catch((reason: Error) => current && setSettled({ key, id, data: null, error: reason.message }))
    return () => {
      current = false
    }
  }, [key, id])

  const reload = useCallback(() => setTick((value) => value + 1), [])
  const answered = settled.id === id
  return {
    data: settled.key === key ? settled.data : null,
    error: answered ? settled.error : null,
    loading: !answered,
    reload,
  }
}
