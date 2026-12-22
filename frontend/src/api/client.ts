import type { AppStatus, AvailableChallenge, AvailableChallenges, Badge, BadgeList, ChallengeHistory, ChallengeView, DayChanges, SyncRunView, SyncState } from './types.ts'

export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function readJson<T>(response: Response): Promise<T> {
  if (!response.ok) {
    throw new ApiError(response.status, `HTTP ${response.status}`)
  }
  return (await response.json()) as T
}

async function getJson<T>(path: string): Promise<T> {
  return readJson<T>(await fetch(path))
}

async function postJson<T>(path: string): Promise<T> {
  return readJson<T>(await fetch(path, { method: 'POST' }))
}

export const api = {
  status: () => getJson<AppStatus>('/api/status'),
  challenges: (month: string) => getJson<ChallengeView[]>(`/api/challenges?month=${month}`),
  history: (id: number) => getJson<ChallengeHistory>(`/api/challenges/${id}/history`),
  day: (day: string) => getJson<DayChanges>(`/api/days/${day}`),
  syncState: () => getJson<SyncState>('/api/sync'),
  availableChallenges: () => getJson<AvailableChallenges>('/api/available-challenges'),
  hideAvailable: (id: number) => postJson<AvailableChallenge>(`/api/available-challenges/${id}/hide`),
  restoreAvailable: (id: number) => postJson<AvailableChallenge>(`/api/available-challenges/${id}/restore`),
  badges: () => getJson<BadgeList>('/api/badges'),
  trackBadge: (id: number) => postJson<Badge>(`/api/badges/${id}/track`),
  untrackBadge: (id: number) => postJson<Badge>(`/api/badges/${id}/untrack`),
  hideBadge: (id: number) => postJson<Badge>(`/api/badges/${id}/hide`),
  restoreBadge: (id: number) => postJson<Badge>(`/api/badges/${id}/restore`),
}

export type SyncOutcome =
  | { kind: 'STARTED'; run: SyncRunView }
  | { kind: 'RUNNING' }
  | { kind: 'TOO_SOON'; retryAfterSeconds: number | null }

const HTTP_ACCEPTED = 202
const HTTP_CONFLICT = 409
const HTTP_TOO_MANY_REQUESTS = 429

export function parseRetryAfter(value: string | null): number | null {
  const seconds = Number(value)
  return value !== null && value.trim() !== '' && Number.isFinite(seconds) && seconds >= 0 ? seconds : null
}

/** Starts a synchronisation: 202 started, 409 one is already running, 429 too soon after the previous one. */
export async function startSync(): Promise<SyncOutcome> {
  const response = await fetch('/api/sync', { method: 'POST' })
  switch (response.status) {
    case HTTP_ACCEPTED:
      return { kind: 'STARTED', run: (await response.json()) as SyncRunView }
    case HTTP_CONFLICT:
      return { kind: 'RUNNING' }
    case HTTP_TOO_MANY_REQUESTS:
      return { kind: 'TOO_SOON', retryAfterSeconds: parseRetryAfter(response.headers.get('Retry-After')) }
    default:
      throw new ApiError(response.status, `HTTP ${response.status}`)
  }
}
