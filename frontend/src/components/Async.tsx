import type { ReactNode } from 'react'
import type { Loaded } from '../useAsync.ts'

type Props<T> = { state: Loaded<T>; children: (data: T) => ReactNode }

/** Shows a loading line or an error with a retry button until the data is there. */
export function Async<T>({ state, children }: Readonly<Props<T>>) {
  if (state.error !== null) {
    return (
      <div className="notice notice--bad" role="alert">
        <p>Nie udało się wczytać danych ({state.error}).</p>
        <button type="button" className="button" onClick={state.reload}>
          Spróbuj ponownie
        </button>
      </div>
    )
  }
  if (state.data === null) {
    return <p className="muted">Wczytuję…</p>
  }
  return <>{children(state.data)}</>
}
