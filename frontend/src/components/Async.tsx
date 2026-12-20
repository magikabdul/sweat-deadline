import type { ReactNode } from 'react'
import type { Loaded } from '../useAsync.ts'
import { useToast } from './toastContext.ts'

type Props<T> = { state: Loaded<T>; children: (data: T) => ReactNode }

/** Shows a loading line or an error with a retry button until the data is there. */
export function Async<T>({ state, children }: Readonly<Props<T>>) {
  const toast = useToast()

  async function retry() {
    const error = await state.reload()
    toast.show(
      error === null
        ? { tone: 'good', text: 'Dane wczytane.' }
        : { tone: 'bad', text: `Nadal nie udaje się wczytać danych (${error}).` },
    )
  }

  if (state.data !== null) {
    return <>{children(state.data)}</>
  }
  if (state.error !== null) {
    return (
      <div className="notice notice--bad" role="alert">
        <p>Nie udało się wczytać danych ({state.error}).</p>
        <button type="button" className="button" onClick={retry}>
          Spróbuj ponownie
        </button>
      </div>
    )
  }
  return <p className="muted">Wczytuję…</p>
}
