import { useCallback, useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { ToastContext } from './toastContext.ts'
import type { Toast, ToastTone } from './toastContext.ts'

type Shown = Toast & { id: number }

const LIFETIME_MS: Record<ToastTone, number> = { info: 8_000, good: 8_000, warn: 10_000, bad: 15_000 }

function ToastItem({ toast, onClose }: Readonly<{ toast: Shown; onClose: (id: number) => void }>) {
  const { id, tone, sticky } = toast
  useEffect(() => {
    if (sticky) {
      return undefined
    }
    const timer = setTimeout(() => onClose(id), LIFETIME_MS[tone])
    return () => clearTimeout(timer)
  }, [id, tone, sticky, onClose])

  return (
    <li className={`toast toast--${tone}`}>
      {/* a failure interrupts a screen reader, everything else waits its turn */}
      {tone === 'bad' ? <span role="alert">{toast.text}</span> : <output>{toast.text}</output>}
      <button type="button" className="toast__close" aria-label="Zamknij powiadomienie" onClick={() => onClose(id)}>
        ×
      </button>
      {/* the bottom edge: running while we wait for something, otherwise counting down to the close */}
      {sticky ? (
        <progress className="toast__progress" aria-label="Trwa" />
      ) : (
        <span className="toast__timer" style={{ animationDuration: `${LIFETIME_MS[tone]}ms` }} aria-hidden="true" />
      )}
    </li>
  )
}

/** Notifications in the bottom right corner; they never cover or block the page. */
export function ToastProvider({ children }: Readonly<{ children: ReactNode }>) {
  const [toasts, setToasts] = useState<Shown[]>([])
  const lastId = useRef(0)

  const dismiss = useCallback((id: number) => setToasts((all) => all.filter((toast) => toast.id !== id)), [])
  const show = useCallback((toast: Toast) => {
    lastId.current += 1
    const id = lastId.current
    setToasts((all) => [...all, { ...toast, id }])
    return id
  }, [])
  const [api] = useState(() => ({ show, dismiss }))

  return (
    <ToastContext value={api}>
      {children}
      <ul className="toasts">
        {toasts.map((toast) => (
          <ToastItem key={toast.id} toast={toast} onClose={dismiss} />
        ))}
      </ul>
    </ToastContext>
  )
}
