export type ChallengeUnit =
  | 'DISTANCE_M'
  | 'ELEVATION_M'
  | 'SWIM_M'
  | 'ACTIVITIES'
  | 'DAYS'
  | 'STEPS'
  | 'SECONDS'
  | 'LIKES'
  | 'ACTIVE_CALORIES'
  | 'COUNT'
  | 'NONE'
  | 'UNKNOWN'

export type PaceStatus = 'DONE' | 'ON_TRACK' | 'BEHIND' | 'MISSED' | 'UPCOMING' | 'NOT_APPLICABLE'

export type DeltaQuality =
  | 'COMPLETE'
  | 'FROM_START'
  | 'SPANS_DAYS'
  | 'IN_PROGRESS'
  | 'NOT_CLOSED'
  | 'PARTIAL'
  | 'BASELINE'
  | 'NO_DATA'

export type ForecastStatus = 'ON_TIME' | 'LATE' | 'WITHIN_REACH' | 'UNREALISTIC' | 'NO_PROGRESS' | 'TOO_FEW_DAYS'

/** When the goal is reached at the recent pace; `daysLate` is positive after the end date, zero or negative in time. */
export type Forecast = {
  status: ForecastStatus
  atRisk: boolean
  finishDate: string | null
  daysLate: number | null
  recentPerDay: number | null
  dataDays: number
  /** The unit counts in jumps (activities, likes), so the date is only a rough guide. */
  approximate: boolean
}

export type Pace = {
  status: PaceStatus
  daysLeft: number | null
  remaining: number | null
  requiredPerDay: number | null
  plannedPerDay: number | null
  expectedByToday: number | null
  paceRatio: number | null
}

/** The owner's place in the weekly step ranking; `gap` is the lead on the podium, the missing steps below it. */
export type Standing = {
  rank: number
  onPodium: boolean
  rivalSteps: number | null
  gap: number | null
  /** When the place of an ended week was recorded as final; null while it is not final. */
  finalAt: string | null
}

export type ChallengeView = {
  id: number
  source: 'BADGE' | 'VIRTUAL' | 'AD_HOC'
  name: string
  badgeKey: string | null
  kind: 'CUMULATIVE' | 'ONE_TIME'
  categoryId: number | null
  unit: ChallengeUnit
  unitId: number | null
  goal: number | null
  startDate: string | null
  endDate: string | null
  state: 'ACTIVE' | 'ENDED' | 'LEFT'
  phase: 'UPCOMING' | 'RUNNING' | 'ENDED' | 'LEFT'
  progress: number | null
  progressAt: string | null
  percent: number | null
  earned: boolean
  earnedAt: string | null
  joinedSeenAt: string | null
  finalSource: 'COMPLETED' | 'DETAIL' | 'LAST_SNAPSHOT' | null
  pace: Pace
  standing: Standing | null
  /** Null when the challenge is not forecast: finished, not running, no goal or dates, weekly ranking. */
  forecast: Forecast | null
}

export type DayProgress = {
  date: string
  progress: number | null
  delta: number | null
  quality: DeltaQuality
  baseDate: string | null
  baseAt: string | null
  endAt: string | null
  closed: boolean
  includesEarlierDays: boolean
  fullDay: boolean
}

export type SyncRunView = {
  id: number
  trigger: 'SCHEDULED' | 'STARTUP' | 'MANUAL' | 'AUTOMATIC'
  startedAt: string
  finishedAt: string | null
  status: 'RUNNING' | 'OK' | 'PARTIAL' | 'FAILED'
  badgeStatus: 'OK' | 'FAILED' | 'SKIPPED' | null
  virtualStatus: 'OK' | 'FAILED' | 'SKIPPED' | null
  adHocStatus: 'OK' | 'FAILED' | 'SKIPPED' | null
  /** null: the list was not due in that run (it is read every 6 hours at most) */
  availableStatus: 'OK' | 'FAILED' | 'SKIPPED' | null
  /** null: the badge lists were not due in that run (they are read once a day at most) */
  badgeProgressStatus: 'OK' | 'FAILED' | 'SKIPPED' | null
  errorCode: string | null
  error: string | null
  challenges: number | null
  snapshots: number | null
  watchUploadedAt: string | null
  changed: number | null
}

export type DayEntry = { challenge: ChallengeView; progress: DayProgress }

export type DayChanges = {
  date: string
  challenges: DayEntry[]
  joined: ChallengeView[]
  earned: ChallengeView[]
  ended: ChallengeView[]
  syncRuns: SyncRunView[]
}

export type ChallengeHistory = { challenge: ChallengeView; days: DayProgress[] }

export type SourceProblem = {
  source: 'BADGE' | 'VIRTUAL' | 'AD_HOC' | 'AVAILABLE' | 'BADGE_PROGRESS' | 'WATCH' | null
  problem: 'LOGIN' | 'REFUSED' | 'CHANGED'
  code: string | null
  lastGoodRead: string | null
}

export type SyncState = {
  garmin: {
    state: 'READY' | 'NOT_CONFIGURED' | 'NO_TOKENS' | 'LOGIN_REQUIRED'
    reason: string | null
    accessExpiresAt: string | null
    refreshExpiresAt: string | null
    refreshedAt: string | null
  }
  loginNeeded: boolean
  running: boolean
  lastRun: SyncRunView | null
  lastSuccessfulRun: SyncRunView | null
  stale: boolean
  problems: SourceProblem[]
  watchUploadedAt: string | null
  backoffUntil: string | null
  syncBackoffUntil: string | null
}

/** A badge challenge the owner has not joined (docs/api/rest.md, "AvailableView"). */
export type AvailableChallenge = {
  id: number
  name: string
  badgeKey: string | null
  categoryId: number | null
  unit: ChallengeUnit
  unitId: number | null
  goal: number | null
  startDate: string | null
  endDate: string | null
  phase: 'UPCOMING' | 'RUNNING'
  daysToStart: number | null
  daysRunning: number | null
  daysLeft: number | null
  requiredPerDay: number | null
  plannedPerDay: number | null
  firstSeenAt: string
  hiddenAt: string | null
}

export type AvailableChallenges = { available: AvailableChallenge[]; hidden: AvailableChallenge[] }

/** A streak or badge with a target (docs/api/rest.md, "BadgeView"). */
export type Badge = {
  id: number
  name: string
  badgeKey: string | null
  categoryId: number | null
  unit: ChallengeUnit
  unitId: number | null
  target: number
  /** null while not known: an earned badge is read only once it is followed */
  progress: number | null
  percent: number | null
  remaining: number | null
  repeatable: boolean
  earnedNumber: number
  earnedDate: string | null
  progressReadAt: string | null
  trackedAt: string | null
  hiddenAt: string | null
}

export type BadgeList = { tracked: Badge[]; candidates: Badge[]; hidden: Badge[] }

export type AppStatus = { application: string; version: string }
