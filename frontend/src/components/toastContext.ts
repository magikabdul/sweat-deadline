import { createContext, useContext } from 'react'

export type ToastTone = 'info' | 'good' | 'warn' | 'bad'

/** `sticky` stays until it is dismissed: for something that is still going on. */
export type Toast = { tone: ToastTone; text: string; sticky?: boolean }

export type Toaster = { show: (toast: Toast) => number; dismiss: (id: number) => void }

export const ToastContext = createContext<Toaster>({ show: () => 0, dismiss: () => {} })

/** The one way every action of the user answers. */
export const useToast = () => useContext(ToastContext)
