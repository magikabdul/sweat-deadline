# REST API

Base path `/api`, JSON, served on port 8080 by WebFlux. No authentication: the application is
reachable from the home network only. Dates are ISO (`2026-12-11`), times are ISO instants in UTC
(`2026-12-11T05:40:00Z`), days are Europe/Warsaw days. Values are in the base unit of the
challenge's `unit` (metres, seconds, steps, counts); the UI converts them for display. Errors use
`application/problem+json`.

| Method | Path | Response | Notes |
|--------|------|----------|-------|
| GET | `/api/status` | `{"application": "...", "version": "..."}` | used by the UI |
| GET | `/api/challenges` | `ChallengeView[]` | upcoming and running challenges, most at risk first; one past its end date drops out at once, before the next synchronisation |
| GET | `/api/challenges?month=2026-12` | `ChallengeView[]` | every challenge overlapping the month, ended and left ones included, by start date; 400 for a bad month |
| GET | `/api/challenges/{id}` | `ChallengeView` | 404 when unknown |
| GET | `/api/challenges/{id}/history` | `{challenge: ChallengeView, days: DayProgress[]}` | one entry per day from the first reading to today or the end date; 404 when unknown |
| GET | `/api/available-challenges` | `{available: AvailableView[], hidden: AvailableView[]}` | badge challenges the owner has not joined ([challenges.md](../domain/challenges.md#available-challenges)): `available` running ones first, then upcoming, `hidden` the ones set aside with "not interested"; ended, joined and gone ones are left out |
| POST | `/api/available-challenges/{id}/hide` | `AvailableView` | "not interested": hides it for good, until restored; 404 when unknown |
| POST | `/api/available-challenges/{id}/restore` | `AvailableView` | shows a hidden one again; 404 when unknown |
| GET | `/api/badges` | `{tracked: BadgeView[], candidates: BadgeView[], hidden: BadgeView[]}` | streaks and badges ([badges.md](../domain/badges.md)): the ones the owner follows, the ones to choose from and the hidden ones, each the closest to the target first |
| POST | `/api/badges/{id}/track` | `BadgeView` | follows a badge (also undoes "not interested"); 404 when unknown |
| POST | `/api/badges/{id}/untrack` | `BadgeView` | stops following; 404 when unknown |
| POST | `/api/badges/{id}/hide` | `BadgeView` | "not interested": hides it for good and stops following; 404 when unknown |
| POST | `/api/badges/{id}/restore` | `BadgeView` | shows a hidden one again; 404 when unknown |
| GET | `/api/days/{date}` | `DayChanges` | `date` is an ISO date, `today` or `yesterday`; 400 otherwise |
| GET | `/api/sync` | `SyncState` | Garmin connection and synchronisation state, for the banner |
| POST | `/api/sync` | `202` + `SyncRunView` | starts a synchronisation in the background; `409` while one runs, `429` + `Retry-After` within 10 minutes of the previous one |
| GET | `/api/report` | `ReportDelivery` + `evening` | the latest morning e-mail, the latest evening one under `evening`; 404 before the first of both |
| POST | `/api/report?kind=MORNING\|EVENING` | `ReportDelivery` | sends today's e-mail of that kind (default `MORNING`) unless sent already; waits for the attempt and answers 200 also when it `FAILED`; `409` when sent or being sent, `429` + `Retry-After` within 10 minutes of a failed attempt |

The same data is available to the e-mail report as Java services: `ChallengeQueryService`
(`current()`, `month()`, `one()`, `history()`, `day()`, `syncState()`, `today()`), returning the
records below.

## ChallengeView

| Field | Notes |
|-------|-------|
| `id` | |
| `source` | `BADGE`, `VIRTUAL`, `AD_HOC` (weekly step challenge; hidden while Steps Podium is earned, except a final week ended by then) |
| `name`, `badgeKey` | Garmin's English name and machine key |
| `kind` | `CUMULATIVE`, `ONE_TIME` |
| `categoryId` | Garmin's raw sport category, for an icon ([integration.md](../garmin/integration.md#badge-challenge-fields-verified)) |
| `unit`, `unitId` | `DISTANCE_M`, `ELEVATION_M`, `SWIM_M`, `ACTIVITIES`, `DAYS`, `STEPS`, `SECONDS`, `LIKES`, `ACTIVE_CALORIES`, `COUNT`, `NONE`, `UNKNOWN`; raw id. Exclusive (Connect+) challenges are included; `ACTIVE_CALORIES` (Garmin id 9, kilocalories) and `COUNT` (id 10, a plain count) are the owner's decisions; miles and "challenges" (ids 6, 8) stay `UNKNOWN` with raw values |
| `goal` | null without a measurable goal, and for `AD_HOC` (its step count is no goal) |
| `startDate`, `endDate` | null for virtual challenges |
| `state` | `ACTIVE`, `ENDED`, `LEFT` |
| `phase` | `UPCOMING`, `RUNNING`, `ENDED`, `LEFT` (from the dates) |
| `progress`, `progressAt` | Garmin's running total at the latest reading and its time; null before the first reading |
| `percent` | of the goal, one decimal, capped at 100; null without a goal |
| `earned`, `earnedAt` | `earnedAt` is Garmin's local date-time |
| `joinedSeenAt` | when the application first saw it joined; null if it was joined before the first import |
| `finalSource` | for ended challenges: `COMPLETED`, `DETAIL`, `LAST_SNAPSHOT` |
| `pace` | `{status, daysLeft, remaining, requiredPerDay, plannedPerDay, expectedByToday, paceRatio}`; status `DONE`, `ON_TRACK`, `BEHIND`, `MISSED`, `UPCOMING`, `NOT_APPLICABLE` ([challenges.md](../domain/challenges.md#required-pace)); for `AD_HOC` only `status` and `daysLeft` |
| `forecast` | `{status, atRisk, finishDate, daysLate, recentPerDay, dataDays, approximate}` or null when the challenge is not forecast; status `ON_TIME`, `LATE`, `WITHIN_REACH` (what is left fits one typical active day; not at risk), `UNREALISTIC`, `NO_PROGRESS`, `TOO_FEW_DAYS`; `finishDate` and `daysLate` (positive after the end) null without a usable pace ([challenges.md](../domain/challenges.md#finish-forecast)) |
| `standing` | `AD_HOC` only, else null: `{rank, onPodium, rivalSteps, gap, finalAt}`. `finalAt`: when the place of an ended week was recorded as final, null while it is not ([challenges.md](../domain/challenges.md#final-result)). `rivalSteps` is the 3rd place from below the podium, the 4th from on it; `gap` the missing steps or the lead. Both null without such a player ([challenges.md](../domain/challenges.md#weekly-step-challenge)) |

## BadgeView

`{id, name, badgeKey, categoryId, unit, unitId, target, progress, percent, remaining, repeatable, earnedNumber,
earnedDate, progressReadAt, trackedAt, hiddenAt}`. `id` is the application's own. `progress` is null while not known (an
earned badge is read only while followed), then `percent` (whole percentage of the target, at most 100) and
`remaining` are null too. `repeatable` badges can be earned again; `earnedNumber` says how many times they were.
`trackedAt` and `hiddenAt` are the owner's choices, null otherwise. The application never earns a badge.

## AvailableView

`{id, name, badgeKey, categoryId, unit, unitId, goal, startDate, endDate, phase, daysToStart, daysRunning, daysLeft,
requiredPerDay, plannedPerDay, firstSeenAt, hiddenAt}`. `id` is the application's own (not Garmin's). `phase` is `UPCOMING` or
`RUNNING`; `daysToStart` only for an upcoming challenge, `daysRunning` (0 on its first day) only for a running one; `daysLeft`
counts today (for an upcoming one: all its days); `requiredPerDay` is `goal / daysLeft`, what joining today would need, and
`plannedPerDay` is `goal / all days`, what the challenge asked for from its first day (both null without a goal or an
end date); `hiddenAt` is null while the challenge is visible. The application never joins a challenge: that is done in
Garmin Connect.

## DayProgress

`{date, progress, delta, quality, baseDate, baseAt, endAt, closed, includesEarlierDays, fullDay}`.

- `quality`: `COMPLETE`, `FROM_START`, `SPANS_DAYS` (the delta also holds progress made before
  `date`, since the reading at `baseAt`), `IN_PROGRESS` (today, not closed yet), `NOT_CLOSED` (a
  past day whose evening run failed or was missed: progress only up to `endAt`), `PARTIAL` (the
  delta counts from the first reading at `baseAt`), `BASELINE` (first reading, no delta) or
  `NO_DATA` (no reading that day: `progress` and `delta` are null, never zero).
- `closed`: the day's last reading closes the day. `includesEarlierDays`: the delta starts before
  `date`. `fullDay`: the delta is exactly that day's progress (`COMPLETE` or `FROM_START`).

Definitions in [challenges.md](../domain/challenges.md#daily-delta).

## DayChanges

```json
{
  "date": "2026-12-11",
  "challenges": [{"challenge": {"...": "ChallengeView"}, "progress": {"...": "DayProgress"}}],
  "joined": ["ChallengeView"],
  "earned": ["ChallengeView"],
  "ended": ["ChallengeView"],
  "syncRuns": ["SyncRunView"]
}
```

`challenges` holds every challenge running that day (once first seen), by name. `joined`,
`earned` and `ended` are the challenges first seen joined, earned, or on their last day that day.
`syncRuns` are the synchronisations started that day, failed ones included. `ChallengeView`s
carry today's progress and pace.

## ReportDelivery

`{reportDate, kind, status, trigger, attemptedAt, sentAt, stale, errorCode, attempts}`: `kind`
`MORNING` or `EVENING`; `status` `SENDING`, `SENT` or `FAILED`; `trigger` `SCHEDULED`, `MANUAL` or
`RETRY`; `stale` true when Garmin was not read in time; `errorCode` only when failed; `attempts`
how many times sending was tried. `GET` returns the latest morning delivery's fields at the top
level and the latest evening one as `evening` (each left out before its first one). See
[../reports/morning-email.md](../reports/morning-email.md) and
[../reports/evening-email.md](../reports/evening-email.md).

## SyncState and SyncRunView

```json
{
  "garmin": {"state": "READY", "reason": null, "accessExpiresAt": "...", "refreshExpiresAt": "...", "refreshedAt": "..."},
  "loginNeeded": false,
  "running": false,
  "watchUploadedAt": "...",
  "backoffUntil": null,
  "syncBackoffUntil": null,
  "lastRun": {"id": 12, "trigger": "SCHEDULED", "startedAt": "...", "finishedAt": "...", "status": "OK",
              "badgeStatus": "OK", "virtualStatus": "OK", "adHocStatus": "OK", "availableStatus": "OK", "badgeProgressStatus": "OK", "errorCode": null, "error": null,
              "challenges": 8, "snapshots": 7, "changed": 2, "watchUploadedAt": "..."},
  "lastSuccessfulRun": {"...": "SyncRunView, the latest run that read the badge challenges"},
  "stale": false,
  "problems": []
}
```

- `garmin.state`: `READY`, `NOT_CONFIGURED` (encryption key missing or invalid), `NO_TOKENS`,
  `LOGIN_REQUIRED`; `reason` says what to do in plain words.
- `watchUploadedAt`: when the watch had last uploaded to Garmin, as of the latest run that knew
  it; left out or null when unknown. `syncBackoffUntil`: the end of the pause of the automatic synchronisations alone (the hourly refresh), null
  while they run even if the watch check is paused; `backoffUntil`: the automatic refresh is
  [paused](../domain/challenges.md#automatic-refresh) until then.
- `trigger`: `SCHEDULED`, `STARTUP`, `MANUAL` or `AUTOMATIC`; `changed`: challenges whose reading
  differs from the one before.
- `loginNeeded`: **"Garmin login needed again"** - the owner has to run tools/garmin-login and
  hand the tokens over (`NO_TOKENS` or `LOGIN_REQUIRED`).
- `lastRun.errorCode`: why the last run failed, e.g. `FORBIDDEN` or `RATE_LIMITED` (Garmin
  blocked the client; the next scheduled run tries again), `UNAVAILABLE`, `BAD_RESPONSE`.
- `lastSuccessfulRun`: the latest run that read the joined badge challenges (a run that read only
  the virtual list does not count).
- `stale`: the badge challenges were not read within 18 hours.
- `problems`: the Garmin sources that stopped working, empty while everything reads well
  ([Garmin health](../domain/challenges.md#garmin-health)). Each entry:
  `{"source": "VIRTUAL", "problem": "REFUSED", "code": "FORBIDDEN", "lastGoodRead": "..."}`; `source` is `BADGE`,
  `VIRTUAL`, `AD_HOC`, `AVAILABLE` (the list of challenges not joined), `BADGE_PROGRESS` (the badge lists of the streaks and badges), `WATCH` (the light watch check: the
  data is read but the refresh after an upload is lost, [see](../domain/challenges.md#the-watch-check-warning); only
  while every list reads well), or null for a login needed for the whole access (then `code` is null too); `problem` is
  `LOGIN`, `REFUSED` or `CHANGED`; `lastGoodRead` is null when the source was never read.

Actuator (port 8081): `/actuator/health`, `/actuator/health/liveness`,
`/actuator/health/readiness`, `/actuator/info`, `/actuator/prometheus` (Micrometer Prometheus registry).
