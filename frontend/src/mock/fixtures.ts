import type {
  AvailableChallenge,
  AvailableChallenges,
  Badge,
  BadgeList,
  ChallengeHistory,
  ChallengeUnit,
  ChallengeView,
  DayChanges,
  DayProgress,
  DeltaQuality,
  PaceStatus,
  SyncRunView,
  SyncState,
} from '../api/types.ts'

/** Synthetic data for the dev server and the tests; it mirrors the shapes of docs/api/rest.md, not anyone's real account. */

const DAY_MS = 86_400_000

export function addDays(isoDate: string, days: number): string {
  return new Date(Date.parse(`${isoDate}T12:00:00Z`) + days * DAY_MS).toISOString().slice(0, 10)
}

type Spec = {
  id: number
  name: string
  unit: ChallengeUnit
  unitId: number | null
  goal: number | null
  progress: number
  status: PaceStatus
  length?: number
  source?: ChallengeView['source']
  kind?: ChallengeView['kind']
  earned?: boolean
  key?: string
  category?: number
  standing?: ChallengeView['standing']
  forecast?: (today: string) => ChallengeView['forecast']
}

function forecast(status: NonNullable<ChallengeView['forecast']>['status'], endOffset: number | null, perDay: number | null, approximate = false) {
  return (today: string): ChallengeView['forecast'] => ({
    status,
    atRisk: status === 'LATE' || status === 'NO_PROGRESS',
    // the mock challenges end 13 days from today; endOffset is the finish relative to that end
    finishDate: endOffset === null ? null : addDays(today, 13 + endOffset),
    daysLate: endOffset,
    recentPerDay: perDay,
    dataDays: status === 'TOO_FEW_DAYS' ? 1 : 7,
    approximate,
  })
}

const SPECS: Spec[] = [
  { id: 1, name: 'Running - Stage 4', key: 'challenge_total_run_300km_2026_10', category: 1, unit: 'DISTANCE_M', unitId: 1, goal: 300_000, progress: 52_683.66, status: 'BEHIND', length: 31, forecast: forecast('UNREALISTIC', null, 900) },
  { id: 2, name: 'Step Month', key: 'challenge_total_step_300k_2026_12', category: 4, unit: 'STEPS', unitId: 5, goal: 300_000, progress: 81_697, status: 'BEHIND', length: 31, forecast: forecast('UNREALISTIC', null, 3_100) },
  { id: 3, name: 'Time to Walk', key: 'challenge_total_walk_15_hours_2026_12', category: 5, unit: 'SECONDS', unitId: 7, goal: 54_000, progress: 9_167.75, status: 'BEHIND', length: 31, forecast: forecast('LATE', 4, 2_400) },
  { id: 4, name: 'Calorie Burn', key: 'challenge_total_8000_calories_2026_12', category: 15, unit: 'ACTIVE_CALORIES', unitId: 9, goal: 8_000, progress: 5_419, status: 'ON_TRACK', length: 31, forecast: forecast('ON_TIME', -3, 420) },
  { id: 5, name: 'Intense Month', key: 'challenge_weekly_intensity_2026_12', category: 15, unit: 'COUNT', unitId: 10, goal: 2, progress: 2, status: 'DONE', length: 31, earned: true },
  { id: 6, name: 'Active Month', key: 'challenge_total_activity_20_2026_12', category: 9, unit: 'ACTIVITIES', unitId: 3, goal: 20, progress: 18, status: 'ON_TRACK', length: 31, forecast: forecast('ON_TIME', 0, 1, true) },
  { id: 7, name: 'Balanced HRV', key: 'challenge_hrv_balanced_2026_12', category: 15, unit: 'DAYS', unitId: 4, goal: 14, progress: 14, status: 'DONE', length: 31, earned: true },
  { id: 8, name: 'Weekly 40K steps', key: 'adhoc_steps_40k', category: 4, unit: 'STEPS', unitId: 5, goal: null, progress: 24_996, status: 'BEHIND', length: 7, source: 'AD_HOC', standing: { rank: 5, onPodium: false, rivalSteps: 28_408, gap: 3_412, finalAt: null } },
  { id: 9, name: 'Weekend Walking', key: 'challenge_walk_3mi_2026_12', category: 5, unit: 'NONE', unitId: 0, goal: null, progress: 0, status: 'NOT_APPLICABLE', length: 31, kind: 'ONE_TIME' },
  { id: 10, name: 'Appalachian Trail', key: 'virtual_hike_appalachian_trail', category: 12, unit: 'DISTANCE_M', unitId: 1, goal: 3_500_000, progress: 1_798_822, status: 'NOT_APPLICABLE', source: 'VIRTUAL' },
  { id: 11, name: 'Mile Challenge', key: 'challenge_total_run_50miles_2026_12', category: 1, unit: 'UNKNOWN', unitId: 6, goal: 10, progress: 3, status: 'ON_TRACK', length: 31, forecast: forecast('TOO_FEW_DAYS', null, null) },
  { id: 12, name: 'Long Run Month', key: 'challenge_total_run_50km_2026_12', category: 1, unit: 'DISTANCE_M', unitId: 1, goal: 50_000, progress: 42_000, status: 'BEHIND', length: 31, forecast: forecast('WITHIN_REACH', 6, 600) },
  { id: 13, name: 'Swim Month', key: 'challenge_total_swim_5_hours_2026_12', category: 14, unit: 'SECONDS', unitId: 7, goal: 18_000, progress: 0, status: 'BEHIND', length: 31, forecast: forecast('UNREALISTIC', null, 0) },
]

function challenge(spec: Spec, today: string): ChallengeView {
  const virtual = spec.source === 'VIRTUAL'
  const length = spec.length ?? 31
  const startDate = virtual ? null : addDays(today, -Math.min(length - 1, 17))
  const endDate = virtual || startDate === null ? null : addDays(startDate, length - 1)
  const daysLeft = endDate === null ? null : Math.round((Date.parse(endDate) - Date.parse(today)) / DAY_MS) + 1
  const remaining = spec.goal === null ? null : Math.max(spec.goal - spec.progress, 0)
  const required = remaining !== null && daysLeft ? remaining / daysLeft : null
  const planned = spec.goal !== null && !virtual ? spec.goal / length : null
  return {
    id: spec.id,
    source: spec.source ?? 'BADGE',
    name: spec.name,
    badgeKey: spec.key ?? null,
    kind: spec.kind ?? 'CUMULATIVE',
    categoryId: spec.category ?? null,
    unit: spec.unit,
    unitId: spec.unitId,
    goal: spec.goal,
    startDate,
    endDate,
    state: 'ACTIVE',
    phase: 'RUNNING',
    progress: spec.progress,
    progressAt: `${today}T05:40:00Z`,
    percent: spec.goal ? Math.min(Math.round((spec.progress / spec.goal) * 1000) / 10, 100) : null,
    earned: spec.earned ?? false,
    earnedAt: spec.earned ? `${addDays(today, -2)}T14:03:00` : null,
    joinedSeenAt: null,
    finalSource: null,
    pace: {
      status: spec.status,
      daysLeft,
      remaining,
      requiredPerDay: required,
      plannedPerDay: planned,
      expectedByToday: planned === null ? null : planned * Math.min(length - 1, 17),
      paceRatio: planned && required !== null ? required / planned : null,
    },
    standing: spec.standing ?? null,
    forecast: spec.forecast?.(today) ?? null,
  }
}

export function challenges(today: string): ChallengeView[] {
  return SPECS.map((spec) => challenge(spec, today))
}

const RUN_OK: SyncRunView = {
  id: 12,
  trigger: 'SCHEDULED',
  startedAt: '2026-12-18T05:40:00Z',
  finishedAt: '2026-12-18T05:40:09Z',
  status: 'OK',
  badgeStatus: 'OK',
  virtualStatus: 'OK',
  adHocStatus: 'OK',
  availableStatus: 'OK',
  badgeProgressStatus: 'OK',
  errorCode: null,
  error: null,
  challenges: 31,
  snapshots: 28,
  watchUploadedAt: '2026-12-18T05:14:00Z',
  changed: 3,
}

export function syncState(overrides: Partial<SyncState> = {}): SyncState {
  return {
    garmin: {
      state: 'READY',
      reason: null,
      accessExpiresAt: '2026-12-18T20:00:00Z',
      refreshExpiresAt: '2027-01-16T03:15:00Z',
      refreshedAt: '2026-12-18T03:15:00Z',
    },
    loginNeeded: false,
    running: false,
    lastRun: RUN_OK,
    lastSuccessfulRun: RUN_OK,
    stale: false,
    problems: [],
    watchUploadedAt: '2026-12-18T05:14:00Z',
    backoffUntil: null,
    syncBackoffUntil: null,
    ...overrides,
  }
}

export const syncRun = RUN_OK

const CLOSING_TIME: Record<DeltaQuality, string> = {
  COMPLETE: '22:45',
  FROM_START: '22:45',
  SPANS_DAYS: '22:45',
  IN_PROGRESS: '12:10',
  NOT_CLOSED: '12:10',
  PARTIAL: '22:45',
  BASELINE: '22:45',
  NO_DATA: '22:45',
}

function day(date: string, progress: number | null, delta: number | null, quality: DeltaQuality): DayProgress {
  return {
    date,
    progress,
    delta,
    quality,
    baseDate: delta === null ? null : addDays(date, -1),
    baseAt: delta === null ? null : `${addDays(date, -1)}T22:45:00Z`,
    endAt: progress === null ? null : `${date}T${CLOSING_TIME[quality]}:00Z`,
    closed: quality === 'COMPLETE' || quality === 'FROM_START' || quality === 'SPANS_DAYS',
    includesEarlierDays: quality === 'SPANS_DAYS',
    fullDay: quality === 'COMPLETE' || quality === 'FROM_START',
  }
}

export function history(id: number, today: string): ChallengeHistory {
  const view = challenges(today).find((item) => item.id === id) ?? challenges(today)[0]
  const qualities: [DeltaQuality, number | null][] = [
    ['FROM_START', 4200],
    ['COMPLETE', 6100],
    ['COMPLETE', 0],
    ['NO_DATA', null],
    ['SPANS_DAYS', 9300],
    ['COMPLETE', 7400],
    ['NOT_CLOSED', 3100],
    ['SPANS_DAYS', 8800],
    ['IN_PROGRESS', 2500],
  ]
  const days: DayProgress[] = []
  let total = 0
  qualities.forEach(([quality, delta], index) => {
    const date = addDays(today, index - qualities.length + 1)
    total += delta ?? 0
    days.push(day(date, delta === null ? null : total, delta, quality))
  })
  return { challenge: view, days }
}

export function dayChanges(requested: string, today: string): DayChanges {
  const date = ({ today, yesterday: addDays(today, -1) } as Record<string, string>)[requested] ?? requested
  const views = challenges(today)
  const pick = (index: number) => views[index]
  const open = date === today
  return {
    date,
    challenges: [
      { challenge: pick(0), progress: day(date, 52_683, 4_210, open ? 'IN_PROGRESS' : 'COMPLETE') },
      { challenge: pick(1), progress: day(date, 81_697, 8_912, open ? 'IN_PROGRESS' : 'COMPLETE') },
      { challenge: pick(2), progress: day(date, 9_167, 2_700, 'SPANS_DAYS') },
      { challenge: pick(3), progress: day(date, 5_419, 640, open ? 'IN_PROGRESS' : 'NOT_CLOSED') },
      { challenge: pick(5), progress: day(date, 18, 1, 'COMPLETE') },
      { challenge: pick(7), progress: day(date, 24_996, null, 'BASELINE') },
      { challenge: pick(9), progress: day(date, null, null, 'NO_DATA') },
      // finished and one-time challenges: the view leaves them out
      { challenge: pick(4), progress: day(date, 2, 1, 'COMPLETE') },
      { challenge: pick(8), progress: day(date, 0, 0, 'COMPLETE') },
    ],
    joined: [],
    earned: [pick(4)],
    ended: [],
    syncRuns: [RUN_OK],
  }
}

type AvailableSpec = Omit<
  AvailableChallenge,
  'phase' | 'daysToStart' | 'daysRunning' | 'daysLeft' | 'requiredPerDay' | 'plannedPerDay' | 'startDate' | 'endDate' | 'firstSeenAt' | 'hiddenAt'
> & { startOffset: number; length: number }

const AVAILABLE_SPECS: AvailableSpec[] = [
  { id: 101, name: 'Run 300 km', badgeKey: 'challenge_total_run_300km_2026_12', categoryId: 1, unit: 'DISTANCE_M', unitId: 1, goal: 300_000, startOffset: -9, length: 31 },
  { id: 102, name: 'Walk 15 Hours', badgeKey: 'challenge_total_walk_15_hours_2026_12', categoryId: 5, unit: 'SECONDS', unitId: 7, goal: 54_000, startOffset: -3, length: 31 },
  { id: 103, name: 'Step Month', badgeKey: 'challenge_total_step_300k_2027_01', categoryId: 4, unit: 'STEPS', unitId: 5, goal: 300_000, startOffset: 12, length: 31 },
  { id: 104, name: 'Weekend 15K', badgeKey: 'challenge_run_15k_2027_01', categoryId: 1, unit: 'NONE', unitId: 0, goal: null, startOffset: 20, length: 2 },
]

function availableChallenge(spec: AvailableSpec, today: string, hiddenAt: string | null): AvailableChallenge {
  const startDate = addDays(today, spec.startOffset)
  const endDate = addDays(startDate, spec.length - 1)
  const upcoming = spec.startOffset > 0
  const daysLeft = upcoming ? spec.length : spec.length + spec.startOffset
  const { startOffset, length, ...rest } = spec
  return {
    ...rest,
    startDate,
    endDate,
    phase: upcoming ? 'UPCOMING' : 'RUNNING',
    daysToStart: upcoming ? startOffset : null,
    daysRunning: upcoming ? null : -startOffset,
    daysLeft,
    requiredPerDay: spec.goal === null ? null : Math.round(spec.goal / daysLeft),
    plannedPerDay: spec.goal === null ? null : Math.round(spec.goal / length),
    firstSeenAt: `${addDays(today, Math.min(startOffset, 0))}T05:40:00Z`,
    hiddenAt,
  }
}

/** The reminder list; `hidden` holds the ids the owner chose "not interested" for, `empty` an owner with nothing to join. */
export function availableChallenges(today: string, hidden: ReadonlySet<number> = new Set(), empty = false): AvailableChallenges {
  const all = empty ? [] : AVAILABLE_SPECS
  return {
    available: all.filter((spec) => !hidden.has(spec.id)).map((spec) => availableChallenge(spec, today, null)),
    hidden: all.filter((spec) => hidden.has(spec.id)).map((spec) => availableChallenge(spec, today, `${today}T08:00:00Z`)),
  }
}

type BadgeSpec = Pick<Badge, 'id' | 'name' | 'badgeKey' | 'categoryId' | 'unit' | 'unitId' | 'target' | 'progress' | 'repeatable' | 'earnedNumber'>

/** Illustrative badges: one of each kind the owner may meet. */
const BADGE_SPECS: BadgeSpec[] = [
  { id: 201, name: 'Thirty Days Walking', badgeKey: 'walk_30_days_goal', categoryId: 5, unit: 'DAYS', unitId: 4, target: 30, progress: 12, repeatable: false, earnedNumber: 0 },
  { id: 202, name: 'Hundred Yoga Sessions', badgeKey: 'yoga_100_times', categoryId: 1, unit: 'ACTIVITIES', unitId: 3, target: 100, progress: 40, repeatable: false, earnedNumber: 0 },
  { id: 203, name: 'Thirty Good Nights', badgeKey: 'sleep_30_days', categoryId: 7, unit: 'DAYS', unitId: 4, target: 30, progress: null, repeatable: true, earnedNumber: 2 },
  { id: 204, name: 'Week of Great Sleep', badgeKey: 'sleep_above_75_score_7_days', categoryId: 7, unit: 'DAYS', unitId: 4, target: 7, progress: 5, repeatable: true, earnedNumber: 3 },
]

function badge(spec: BadgeSpec, today: string, trackedAt: string | null, hiddenAt: string | null): Badge {
  const percent = spec.progress === null ? null : Math.min(Math.floor((spec.progress / spec.target) * 100), 100)
  return {
    ...spec,
    percent,
    remaining: spec.progress === null ? null : Math.max(spec.target - spec.progress, 0),
    earnedDate: spec.earnedNumber > 0 ? addDays(today, -40) : null,
    progressReadAt: spec.progress === null ? null : `${today}T05:40:00Z`,
    trackedAt,
    hiddenAt,
  }
}

/** The streaks and badges; `tracked` and `hidden` hold the ids the owner chose, `empty` an owner with no badge to offer. */
export function badges(
  today: string,
  tracked: ReadonlySet<number> = new Set(),
  hidden: ReadonlySet<number> = new Set(),
  empty = false,
): BadgeList {
  const all = empty ? [] : BADGE_SPECS
  const at = `${today}T08:00:00Z`
  return {
    tracked: all.filter((spec) => tracked.has(spec.id)).map((spec) => badge(spec, today, at, null)),
    candidates: all.filter((spec) => !tracked.has(spec.id) && !hidden.has(spec.id)).map((spec) => badge(spec, today, null, null)),
    hidden: all.filter((spec) => hidden.has(spec.id)).map((spec) => badge(spec, today, null, at)),
  }
}
