import { createContext, useCallback, useContext, useEffect, useEffectEvent, useRef, useState } from 'react'

export type Loaded<T> = {
  data: T | null
  error: string | null
  loading: boolean
  /** Loads again; resolves with the error message, or null when it worked. */
  reload: () => Promise<string | null>
}

/** Changes when the data is to be loaded again: every view below then loads again, keeping what it shows meanwhile. */
export const DataVersion = createContext(0)

type Settled<T> = { key: string | null; id: string | null; data: T | null; error: string | null }

/** Loads data when `key` changes (and on `reload`); an answer for an older request is dropped. */
export function useAsync<T>(load: () => Promise<T>, key: string): Loaded<T> {
  const [settled, setSettled] = useState<Settled<T>>({ key: null, id: null, data: null, error: null })
  const [tick, setTick] = useState(0)
  const version = useContext(DataVersion)
  const id = `${key}#${tick}#${version}`
  const start = useEffectEvent(load)
  const waiting = useRef<((error: string | null) => void)[]>([])

  useEffect(() => {
    let current = true
    const done = (error: string | null) => waiting.current.splice(0).forEach((resolve) => resolve(error))
    start()
      .then((data) => {
        if (current) {
          setSettled({ key, id, data, error: null })
          done(null)
        }
      })
      .catch((reason: Error) => {
        if (current) {
          // a failed refresh keeps what was already shown for the same thing
          setSettled((previous) => ({ key, id, data: previous.key === key ? previous.data : null, error: reason.message }))
          done(reason.message)
        }
      })
    return () => {
      current = false
    }
  }, [key, id])

  const reload = useCallback(
    () =>
      new Promise<string | null>((resolve) => {
        waiting.current.push(resolve)
        setTick((value) => value + 1)
      }),
    [],
  )
  return {
    data: settled.key === key ? settled.data : null,
    // an error stays on screen while the same thing is loaded again, so a background reload never flickers
    error: settled.key === key ? settled.error : null,
    loading: settled.id !== id,
    reload,
  }
}
