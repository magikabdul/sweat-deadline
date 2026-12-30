# Challenges domain

Code: package `challenge` (model, synchronisation, read side), schema in
`src/main/resources/db/migration/V1__challenges.sql`.

## Concepts

- **Challenge** - a Garmin Connect challenge the owner has joined: name, kind, goal, unit, start
  and end date.
- **Snapshot** - Garmin's running total of one challenge as read at one synchronisation. Daily
  history comes from snapshots, because Garmin exposes only the current running total (verified
  in the spike, see [../garmin/integration.md](../garmin/integration.md)).
- **Daily delta** - what was achieved on one day (definition [below](#daily-delta)).
- **Required pace** - what is still needed per remaining day to finish on time:
  `(goal - progress) / days left`, including today.

## What Garmin provides

| Kind | Source | Goal | Progress | Dates |
|------|--------|------|----------|-------|
| Garmin challenge, cumulative (`badgeTypeIds` has 4) | `badgeChallenge/non-completed` | `badgeTargetValue` | running total `badgeProgressValue` | yes |
| Garmin challenge, one-time (`badgeTypeIds` has 1, unit 0) | same | none | none; only `badgeEarnedDate` | yes |
| Virtual (expedition) | `virtualChallenge/inProgress` | `badgeTargetValue` | running total | none |
| Ended (earned or not) | `badgeChallenge/completed` | `badgeTargetValue` | final total | yes |

Both badge lists are requested with `includeExclusive=true`; without it the exclusive (Garmin Connect+)
challenges are missing ([garmin/integration.md](../garmin/integration.md#exclusive-challenges)).

Ad-hoc challenges of `adhocchallenge-service` (created by hand by the owner or friends, a ranking without a
goal) are out of scope by the owner's decision and are not read; the one exception is the weekly step
challenge below. Badge challenges the owner has not joined are read since 0.11.0, only to remind about them
([Available challenges](#available-challenges)); they are no challenges of the owner and are not tracked.

The join date is not exposed (`joinDateLocal` is always `null`): "joined" is detected as a
challenge that appears in a joined list and was absent before.

## Model

Values are stored in Garmin's base unit (metres, seconds, steps, counts) as `NUMERIC(16,3)` and
converted only for display. Raw Garmin ids are kept, so unknown values do not break the
synchronisation.

**challenge** - one row per joined Garmin challenge ever seen.

| Column | From | Notes |
|--------|------|-------|
| `id` | generated | |
| `source` | - | `BADGE`, `VIRTUAL`, `AD_HOC` (the weekly step challenge) |
| `garmin_uuid` | `uuid` | unique with `source` |
| `name` | `badgeChallengeName` | |
| `badge_key` | `badgeKey` | |
| `kind` | `badgeTypeIds`, `badgeUnitId` | `CUMULATIVE` when the types contain 4 (or are missing); `ONE_TIME` otherwise or when the unit is 0 |
| `category_id` | `challengeCategoryId` | raw id, display only |
| `unit`, `unit_id` | `badgeUnitId` | enum `DISTANCE_M`, `ELEVATION_M`, `SWIM_M`, `ACTIVITIES`, `DAYS`, `STEPS`, `SECONDS`, `LIKES`, `ACTIVE_CALORIES`, `COUNT`, `NONE`, `UNKNOWN`; plus the raw id (9 and 10: owner's decision of 18 December 2026, see [garmin/integration.md](../garmin/integration.md)). `UNKNOWN` is logged once as a warning and shown with raw numbers |
| `goal` | `badgeTargetValue` | null for one-time challenges and targets of 0 |
| `start_date`, `end_date` | `startDate`, `endDate` | `LocalDate`; null for virtual challenges |
| `state` | - | `ACTIVE` (in a joined list), `ENDED`, `LEFT` (see [Synchronisation](#synchronisation)) |
| `first_seen_at`, `last_seen_at` | synchronisation time | |
| `joined_seen_at` | synchronisation time | when it first appeared in a joined list; **null** when it was already there at the first import of its list, because the join date is then unknown |
| `ranking`, `rival_progress` | ad-hoc `players[]` | weekly step challenge only, migration `V6` ([below](#weekly-step-challenge)) |
| `ranking_final_at` | synchronisation time | when the final place of an ended week was recorded; null while not final, migration `V7` ([below](#final-result)) |
| `earned_at` | `badgeEarnedDate` | `LocalDateTime`, Garmin's local time |
| `earned_seen_at` | (not from Garmin) | when the application first saw it earned; the e-mails go by it, see [reports/morning-email.md](../reports/morning-email.md#what-counts-as-earned-since-the-last-e-mail) |
| `closed_at`, `final_source` | - | when it was seen ended or left; where the final value came from: `COMPLETED`, `DETAIL`, `LAST_SNAPSHOT` |

"Upcoming", "running" and "ended" are derived from the dates (`ChallengePhase`); the status id
`badgeChallengeStatusId` is not used.

**challenge_snapshot** - one row per challenge and synchronisation that read it.

| Column | Notes |
|--------|-------|
| `challenge_id`, `synced_at` | unique together |
| `sync_run_id` | the run that read it |
| `progress_date` | the day the value belongs to: the day of the read in Europe/Warsaw, but never after the challenge's `end_date` (virtual: never after the day it was earned) |
| `progress` | `badgeProgressValue`; a challenge without a value gets no snapshot |
| `earned` | whether `badgeEarnedDate` was set |
| `closes_day` | whether this reading closes its day ([Closed days](#closed-days)) |
| `source` | `LIST`, `COMPLETED`, `DETAIL` |

No snapshot is stored for a challenge that has not started yet (progress is 0 by definition).

**sync_run** - one row per synchronisation attempt, failed ones included: `trigger`
(`SCHEDULED`, `STARTUP`, `MANUAL`, `AUTOMATIC`), `watch_uploaded_at` (the watch's last upload known
when the run started) and `changed` (challenges whose progress or earned flag differs from the
reading before; both since migration V5), `started_at`, `finished_at`, `status` (`RUNNING`, `OK`,
`PARTIAL`, `FAILED`), `badge_status`, `virtual_status` and `ad_hoc_status` (`OK`, `FAILED`, `SKIPPED`;
`ad_hoc_status` since migration V2), `available_status` (the list of challenges not joined, migration V9: null
when it was not due, [below](#available-challenges)), `badge_error_code`, `virtual_error_code`, `ad_hoc_error_code` and
`available_error_code` (the `GarminFailure` of that list when it failed, null otherwise; since migrations V8 and V9, see
[Garmin health](#garmin-health)),
`error_code` (a `GarminFailure` such as `LOGIN_REQUIRED`, `FORBIDDEN`, `RATE_LIMITED`,
`UNAVAILABLE`, `BAD_RESPONSE`, `NO_TOKENS`, `NOT_CONFIGURED`, or `INTERNAL`, `INTERRUPTED`),
`error` (short text, never a token or a payload), `challenges`, `snapshots`. A run left `RUNNING`
by a stopped application is closed as `FAILED`/`INTERRUPTED` at the next start.

A list read counts only with a JSON array: a successful answer without a body is
`BAD_RESPONSE` (the source `FAILED`), never an empty list, so stored challenges are not taken
for gone.

**garmin_token** - see [../garmin/integration.md](../garmin/integration.md#token-storage-and-refresh-implemented).

## Weekly step challenge

The weekly ad-hoc "40K steps" challenge with friends is stored as a challenge with source `AD_HOC`: name
`Weekly 40K steps`, goal = the level's step count (it differs between weeks, so it is read with every
synchronisation), unit steps, `garmin_uuid` = Garmin's `challengeId`,
progress = the owner's own `totalSteps`, start = the week's first day, end = its **last** day (Garmin's end is
the instant after it). It is read after the other two lists ([garmin/integration.md](../garmin/integration.md#weekly-step-challenge));
a failed read marks the run `PARTIAL` (`ad_hoc_status` `FAILED`) and changes nothing stored.

**The podium counts, not the step count** (owner's rule, 20 December 2026). The monthly "Steps Podium"
badge rewards finishing at least one week of the month in the **top 3** of that week's ranking, so reaching
the level's step count finishes nothing. The level's step count stays in `challenge.goal` but is not shown as
a goal: `ChallengeView` has no `goal` and no `percent` for `AD_HOC`, and a `standing` instead.

- Stored per challenge, from the latest read: `ranking` (Garmin's `currentRanking`; when missing, the place
  the totals give) and `rival_progress`, the third highest total among the **other** players. Nothing else
  about other players is stored: no name, no id.
- From below the podium the rival is the 3rd place and the gap is `rival - own` (at least 1); on the podium it
  is the best total below it (the 4th place) and the gap is the lead `own - rival`. With fewer than three
  other players there is no rival and no gap.
- Status (`pace.status`, no other pace figures): `ON_TRACK` on the podium, `BEHIND` below it; after the week
  `DONE` or `MISSED` the same way (final or not, see below); `UPCOMING` before it, `NOT_APPLICABLE` while the place is not known.

### Final result

Garmin goes on collecting an ended week's steps until about noon of the next day and only then settles the
ranking (the owner's observation), so **Monday gives the verdict**.

- A week is **awaited** while it has ended within the last **3 days**, is not `LEFT` and has no final result.
  Every synchronisation takes it from `challenge/active`; only when that no longer lists it, one more request
  goes to `challenge/previous` ([garmin/integration.md](../garmin/integration.md#weekly-step-challenge)).
- A place read **before 12:30** on the day after the week (`sweat-deadline.sync.ranking-settled-at`) is stored
  like any reading; the steps count for the week's last day. It is **not final**. A week already closed stays
  closed while it is read this way.
- The first reading **at or after** that time is the final result: `ranking_final_at` is set, the state becomes
  `ENDED`, `final_source` `COMPLETED`, and the row is never changed again. With the hourly refresh this happens
  by about 13:30.
- Only a complete answer can be final: the owner's `totalSteps`, and Garmin's `currentRanking` or every other
  player's total. The podium is the top 3 by place; `isWinner` is not used (its meaning is not verified).
- When no such answer comes within the 3 days, the week keeps the place of its last read and stays marked as
  not final.

The card of an ended week says "wynik końcowy", or "stan z ostatniego odczytu, wynik jeszcze nieostateczny".
The e-mails report an ended week while it is not final, and once more when it has become final
([reports/morning-email.md](../reports/morning-email.md#content)). The morning e-mail never lists a week of
steps as ended without its goal.

**Hidden once Steps Podium is earned** (owner's decision): while a challenge whose name contains
"Steps Podium" runs on a day and has been earned by then, `AD_HOC` challenges are left out of the current
list, the month list and that day's changes (so also of the morning e-mail). The badge counts also
once it has left the joined list. They stay stored; when Steps
Podium ends they show again if still running. One exception: a week with a
[final result](#final-result) that had ended by the day the badge was earned stays visible, so the result that
earned it is not hidden. A weekly challenge that disappears from `challenge/active` is closed as
`ENDED` with its last snapshot as the final value (`LAST_SNAPSHOT`) when its end date has passed, otherwise as
`LEFT`; the ended badge challenges are never searched for it (the [final result](#final-result) is read
from the ended ad-hoc ones).

## Synchronisation

`SyncService`, one at a time (a second request while one runs is rejected):

1. Read `badgeChallenge/non-completed?includeExclusive=true`, then `virtualChallenge/inProgress`, then the weekly
   step challenge (below). A failure that makes further requests pointless (login required, 403, 429, no
   tokens) skips every later list.
2. For every list read successfully: create or update each listed challenge (state `ACTIVE`) and
   store its snapshot.
3. A challenge that is `ACTIVE` but missing from a list **read successfully** "vanished". Its
   final value is looked up:
   1. in `badgeChallenge/completed`, paged (see [Paging of the completed list](#paging-of-the-completed-list));
   2. for badge challenges not found there, in `badgeChallenge/{uuid}`: if its end date passed,
      that is the final value (`DETAIL`); if Garmin still reports it joined and running, nothing
      changes (logged as an anomaly);
   3. found nowhere: `ENDED` with the last reading kept (`LAST_SNAPSHOT`) when the end date passed
      or the goal was earned, otherwise `LEFT` (the owner left it).

   A found final value is stored as a snapshot whose `progress_date` is the end date, so progress
   made between the last evening reading and the end of the challenge is not lost but closes the
   challenge's last day. `earned_at` is taken from the same entry.
4. Garmin is read first; everything is written in one transaction afterwards.
5. A list that could not be read changes nothing: its challenges keep their last snapshot and are
   never marked ended or left. If the completed list cannot be read, vanished challenges stay
   `ACTIVE` and the next run tries again (run status `PARTIAL`).

Run status: `OK` when every list and every lookup succeeded, `PARTIAL` when something was read,
`FAILED` when nothing was read. Freshness ("stale") follows the badge list only: a run that read
just the virtual list does not make the data fresh.

A synchronisation runs on its own subscription: a caller that goes away (a client disconnecting
during `POST /api/sync`) neither stops it half-way nor blocks later runs.

### Garmin health

The application reads an unofficial API that may change without notice, so a lasting failure has to be
visible. `GarminHealth` computes it from `sync_run` (nothing else is stored) and `GET /api/sync` shows it as
`problems`, the UI as a banner and the e-mails as warnings.

- **When**: a source (`BADGE`, `VIRTUAL`, `AD_HOC`, `AVAILABLE`, `BADGE_PROGRESS`; `GarminSource`) has a problem when its **two latest attempts both failed**; a
  `SKIPPED` read is no attempt. One failure in between is a blip and shows nothing. It disappears by itself with
  the first good read of that source. A needed login is the exception: it shows at once, for the whole access
  (source null), and replaces the per-source problems.
- **Which kind**, from the stored failure of that source (the run's `error_code` for runs older than V8, and
  `UNAVAILABLE` when neither is known); `GarminFailure.problem()`:

  | Kind | Failures | The owner has to |
  |------|----------|------------------|
  | `LOGIN` | `NOT_CONFIGURED`, `NO_TOKENS`, `LOGIN_REQUIRED` | run tools/garmin-login again |
  | `REFUSED` | `FORBIDDEN`, `RATE_LIMITED`, `UNAVAILABLE` | nothing, wait; the refresh keeps trying (and is [paused](#automatic-refresh)) |
  | `CHANGED` | `BAD_RESPONSE`, `NOT_FOUND` | have the code fixed: Garmin's answer cannot be read |

- **Since when**: `lastGoodRead`, the start of the latest run that read that source (null: never).
- **What counts as a changed answer**: whatever raises `BAD_RESPONSE` while a list is read, such as a body that
  is not a list, a missing profile id or an unreadable response. Not counted (open): the answer for ended
  weeks (`challenge/previous`, the final ranking), which is only logged because the running week is still stored.
- **Not counted among the list attempts**: the light watch check is not recorded in `sync_run`; see
  [the watch check](#the-watch-check-warning) below. A run that ends as `INTERNAL` leaves the source statuses empty, so an
  error of the application itself is never reported as Garmin's. A failure before any list is read (token refresh)
  fails every list (`UNAVAILABLE`, or `BAD_RESPONSE` for an unreadable answer), it is not skipped. A body that cannot
  be decoded is `BAD_RESPONSE` for the list it came from. The list of challenges not joined is the fourth source: its
  failure never changes the run's status (`OK` stays `OK`: the joined challenges are complete without it) and never
  touches a stored challenge.
- **Spacing of the two attempts**: not guaranteed by the pause (held in memory, so a restart starts afresh). Manual
  and start-up runs are at least `min-interval` (10 minutes) apart and automatic ones an hour unless the watch
  uploaded, but the scheduled and e-mail runs are not limited, so two quick runs (even two manual ones 10 minutes
  apart) can raise the warning. That is accepted: it clears itself with the next good read.

### The watch check warning

The light watch check ([automatic refresh](#automatic-refresh)) has a warning of its own, source `WATCH`
(`WatchCheckHealth`, in memory, fed by `WatchMonitor` with every check that really ran: the ticks, the
synchronisations and the e-mail wait).

- **When**: the **two latest checks both failed**. A check skipped by the pause is no attempt. After the first
  failure the checks pause for 15 minutes (`backoff-initial`), so the second attempt comes about 15 minutes later and
  the warning appears then (the pause only grows after further failures: 30 min, 1 h, up to 4 h). One failure
  in between shows nothing.
- **When it ends**: one good check. The check does not run during a pause, so after Garmin recovers the warning can
  stay up for as long as the current pause lasts (up to 4 hours); no extra request is made to clear it earlier.
- **Kind**: the failure of the latest check, as in the table above (`REFUSED`, `CHANGED`; `LOGIN` is shown as the
  usual login warning). `lastGoodRead` is the start of the latest run that knew the watch's upload time (null: none).
- **Only while every list reads well.** A failing list, a needed login included, already says that the data does
  not refresh, and a failing token refresh fails the check too; the watch entry would only add noise. So a needed
  login stays the single `LOGIN` warning.
- **Meaning for the owner**: the data is still read, but the application no longer notices the watch's uploads,
  so progress refreshes about once an hour (`full-interval`) instead of right after an upload. The banner and the
  e-mails word it that way, in the calm `info` tone, **except while the automatic synchronisations are paused**
  (`syncBackoffUntil` is set; a 429 on the check pauses them too, [pauses](#automatic-refresh)): then the hourly
  refresh does not run either, and the warning says the automatic refresh is paused until that time and that the
  scheduled runs, the e-mails and the button still work. The wording follows the running synchronisation pause, not
  the code of the failed check, so it is right after a good synchronisation ended the pause and in the minutes
  between a pause running out and the next check.
- **Storage** (decision): in memory, no migration. A restart forgets the count and the pauses alike; the first
  check after it runs at once and the second about 15 minutes later, so the warning returns within about 15 minutes
  of a restart while the check still fails. A stored result would survive a restart but needs a table and writes for
  a mild warning that restarts rarely hide.
- It does not make the data `stale`: the stale banner and e-mail warning count only list problems.
- **E-mail wait** (`WatchWait`): while the check fails or is paused the upload time is unknown and the wait
  ends at once, so a failing check never delays an e-mail by the 30 minutes; the e-mail carries the warning instead
  (a test covers it).

### Schedule

Cron in `sweat-deadline.zone` (Europe/Warsaw), configurable:

| Job | Default | Why |
|-----|---------|-----|
| morning synchronisation | `0 40 6 * * *` (`SYNC_MORNING_CRON`) | finishes 20 minutes before the 07:00 report, so the report has fresh data and the final values of challenges that ended at midnight |
| evening synchronisation | `0 45 23 * * *` (`SYNC_EVENING_CRON`) | closes the day: the last reading before midnight |
| automatic refresh | `30 */5 6-23 * * *` (`SYNC_REFRESH_CRON`) | [below](#automatic-refresh) |
| token keep-alive | `0 15 3 * * *` | refreshes the Garmin tokens when due, so the 30-day chain stays alive without synchronisations |
| start-up synchronisation | at application start | only when the data is stale: the joined badge challenges were not read within `stale-after` (18 h) |

`POST /api/sync` and the start-up run are refused within `min-interval` (10 minutes) of the
previous run's start, which also keeps a crash-looping pod from hammering Garmin. Scheduling is off
with `sweat-deadline.sync.scheduling-enabled=false` (tests).

A scheduled synchronisation (and the one before an e-mail) that meets a running one waits for it and
then runs, so the evening reading is not lost to an automatic run.

### Automatic refresh

Every tick (5 minutes, 06:00-24:00) makes one light request for the watch's
[last upload](../garmin/integration.md#last-watch-upload). A full synchronisation (`AUTOMATIC`)
follows when

- the upload time differs from the one of the last run that read the badge challenges, or
- the last run started `full-interval` (1 h) ago or earlier: some challenges change without the
  watch. This also holds while the watch check fails or is paused.

The `min-interval` of the manual button does not apply to these runs, but they count for it: within
10 minutes after one the button answers 429.

**Pauses** (held in memory, so a restart starts afresh): a failed watch check pauses the checks,
for 15 minutes (`backoff-initial`), doubled after every further failure up to 4 hours
(`backoff-max`). A synchronisation refused with 403 or 429, or one that could not read the badge
challenges (else every tick would run it again), pauses the automatic synchronisations the same way, and a 429 on the check pauses both. The scheduled morning and evening runs, the e-mails and
the button are not paused. `GET /api/sync` shows the end of a running pause (`backoffUntil`).

**Snapshots** (decision): many runs a day do not change the delta rules, which use only the last
reading of a day and of an earlier day. To keep the table small, while nothing changes a day holds
only the **first and the latest** of the equal readings: a third one replaces the second (its
`synced_at` and run move forward). Equal means the same progress, earned flag, day, `closes_day` and
source. The first reading stays because it is the base of `PARTIAL`.

`DayClosing` is unchanged: only a reading taken at or after the evening cron closes a day, and the
automatic runs after 23:45 count like any other late run.

Garmin itself is only as fresh as the owner's last watch sync: progress synchronised to Garmin
after the evening run (e.g. steps of the evening uploaded the next morning) is counted on the
next day. This is inherent to reading running totals.

### Paging of the completed list

`completed` is documented as **oldest first**, so `start=1&limit=20` returns the oldest entries,
not the recent ones. The application reads it only when a challenge vanished, page by page with
`limit = completed-page-size` (100) and `start` advancing by entries (1, 101, 201, ...), and stops
when every wanted challenge is found, a page is shorter than the limit, a page brings no entry not
seen before, or `completed-max-pages` (10) pages were read.

**Not verified:** whether `start` counts entries or pages, whether `limit` is capped, and whether
the order really stays oldest first beyond the first page. If `start` counts pages, entries beyond
the first page are missed; the single-challenge lookup and the last-snapshot fallback then still
close the challenge, only possibly without the last hours of progress. Whether
`badgeChallenge/{uuid}` returns the owner's progress for an ended challenge, and whether ended
virtual challenges appear in `completed`, is not verified either.

## Daily delta

### Closed days

A day D is **closed** by a reading attributed to D that was taken at or after the last time the
evening cron (`sweat-deadline.sync.evening-cron`) fires on D - the scheduled evening run, or any
manual or start-up run later that evening - or by a final value (`COMPLETED`, `DETAIL`) read on a
later day and attributed back to D, which closes an ended challenge's last day. `DayClosing`
decides it when the snapshot is written and stores it in `challenge_snapshot.closes_day`, so a
later change of the cron does not rewrite history. A reading up to 30 seconds before that time
still counts, because the scheduler may fire a moment early. A day on which the evening cron does not fire
(e.g. a weekday-only cron) is never closed by time.

### Definition

For challenge C and day D (Europe/Warsaw), using `progress_date`:

- **end** = the last snapshot (by `synced_at`) with `progress_date = D`;
- **base** = the last snapshot with the latest `progress_date < D`.

The start side:

| Case | Quality | Delta |
|------|---------|-------|
| no snapshot on D (synchronisations missed or failed) | `NO_DATA` | none: **unknown, never zero** |
| base is the closing reading of D-1 | `COMPLETE` | end - base |
| base is older than D-1, or a reading of D-1 that did not close it | `SPANS_DAYS` | end - base: it also holds progress made before D, since `baseAt`; `includesEarlierDays` is true |
| no base, and C started on D | `FROM_START` | end - 0 |
| no base, C already in progress, one reading on D | `BASELINE` | none: the first reading of a challenge already in progress (first run mid-month, joined late) is a baseline, not a day's progress |
| no base, C already in progress, several readings on D | `PARTIAL` | end - first reading of D (`baseAt`) |

The end side overrides the quality (except `BASELINE` and `NO_DATA`) when D's last reading did
not close it:

| Case | Quality | Meaning |
|------|---------|---------|
| D is today | `IN_PROGRESS` | progress so far, up to `endAt`; the day is still open |
| D is a past day | `NOT_CLOSED` | the evening run failed or was missed: progress only up to `endAt`, the rest is counted on the next day with a reading (whose quality is then `SPANS_DAYS`, or `IN_PROGRESS`/`NOT_CLOSED` with `includesEarlierDays`) |

`fullDay` is true only for `COMPLETE` and `FROM_START`: the delta is exactly that day's progress.
Every other quality must be presented with its qualification, never as a plain day's total.

A day's view (`DayChanges`) also lists the challenges first seen joined that day
(`joined_seen_at`), earned that day (`earned_at`), ending that day (`end_date`), and every
synchronisation started that day with its outcome, so a failed day is visible next to its
`NO_DATA` entries.

## Required pace

For a `CUMULATIVE` challenge with a goal and dates, on day T with the latest progress P:

- `daysLeft` = days from T to the end date, both included;
- `remaining` = max(goal - P, 0); `requiredPerDay` = remaining / daysLeft;
- `plannedPerDay` = goal / all days of the challenge; `expectedByToday` = plannedPerDay x days
  before T;
- `paceRatio` = requiredPerDay / plannedPerDay: above 1 means catching up; current challenges are
  sorted by it (most at risk first); the [finish forecast](#finish-forecast) comes on top of this;
- the weekly step challenge has no pace; its status follows the owner's place
  ([Weekly step challenge](#weekly-step-challenge));
- status: `DONE` (earned or goal reached), `ON_TRACK` (P >= expectedByToday), `BEHIND`, `MISSED`
  (ended without the goal), `UPCOMING`, `NOT_APPLICABLE` (one-time challenges, virtual challenges
  without dates).

## Finish forecast

Version 0.9.0 (owner's decisions of 21 December 2026). For a running challenge the application says when the
goal is reached if the recent pace holds, and flags the challenge as **at risk** when that is after the end. It
uses only the daily history already stored (`ForecastCalculator`, the `forecast` field of `ChallengeView`);
it adds no Garmin request. The flag sits **beside** the pace status: `BEHIND` means behind an even pace today,
the flag means the goal will not be reached in time at the recent pace; neither replaces the other.

**Which challenges.** Only `CUMULATIVE` challenges of the `BADGE` source with a goal and both dates whose pace
status is `ON_TRACK` or `BEHIND` (so running and not finished). Left out (`forecast` is null): the weekly step
challenge (a ranking), virtual challenges without an end date, one-time challenges, finished, upcoming and ended
challenges, and the units `DAYS`, `COUNT` and `NONE`, where a linear pace says nothing. `ACTIVITIES` and
`LIKES` count in jumps: they are forecast but marked `approximate` ("orientacyjnie").

**Recent pace.** The mean per day over the last **7 days before today** (today is still open). A whole day
(`COMPLETE`, `FROM_START`) counts as one day; a closed delta that spans earlier days (`SPANS_DAYS`) counts as the
days it spans, cut to the window together with the same share of its amount, so `dataDays` is at most 7; days with no data, not closed, partial and baseline days do not count. A day without progress
that has data counts as zero.

**Status** (`forecast.status`; `atRisk` is true for `LATE` and `NO_PROGRESS`, the ones that can still be saved; `WITHIN_REACH`, `UNREALISTIC`, `ON_TIME` and `TOO_FEW_DAYS` are never flagged):

| Status | When |
|--------|------|
| `TOO_FEW_DAYS` | fewer than **3** measured days in the window: no date, no flag |
| `UNREALISTIC` | the pace still needed (`requiredPerDay`) is more than the owner has shown they can repeat: with *k* = the days left, at most 7: when at least *k* whole days are known, the *k* best of them made less in total than *k* days at that pace (a total, not the *k*-th best day, so rest days do not count against a challenge done on a non-daily rhythm); with fewer whole days known a repeat cannot be judged, so it holds only when not even the best day reached the pace. Without any progress so far it never holds (that is `NO_PROGRESS`). Found on the first real data, with 2-3 days of history (0.9.1). Such a goal is practically lost (owner's rule: no 18 km a day or 15 000 steps for two weeks in winter). It is named "nierealne" and is **not** flagged at risk and not among the challenges to save in the morning e-mail (only counted there): only what can still be saved is a reason to hurry |
| `UNREALISTIC` (nothing made) | the challenge's total progress is **0** once **three quarters** of its days are over (today counts as a day: for a 31-day month from day 24; owner's decision of 29 December 2026). Before that point zero progress is `NO_PROGRESS`, and as soon as anything is recorded the normal rules apply. The wording differs because nothing was ever below the pace: "Nierealne: brak postępu od początku wyzwania" (the UI and the e-mails tell the two apart by the progress being 0, which the pace rule can never produce) |
| `NO_PROGRESS` | the recent pace is 0: no date |
| `LATE` | finish date after the end date |
| `WITHIN_REACH` | would be `LATE` or `NO_PROGRESS`, but what is left fits **one typical active day** (see below): "W zasięgu: wystarczy jeden aktywny dzień". Not flagged. The date, if any, is still given |
| `ON_TIME` | finish date on or before the end date |

Finish date (fixed in 0.13.1, 29 December 2026): **today is worth the larger of the recent pace and what is already made today**, so a big day today is not thrown away; what is left after it is spread over the days from tomorrow: `today + ceil(max(remaining now + made today - max(pace, made today), 0) / pace)`. With less than the pace made today this is the result of an average day, as before; with more it is earlier. Example (invented): 1 000 left, 3 200 made today, pace 1 000 a day: the goal is reached tomorrow, not four days later. `daysLate` is the distance to the end
date (positive after it, zero or negative in time). The unrealistic check comes first, so a goal nobody can
reach is called that and not merely late (21 December 2026, after the first preview). The numbers (7, 3, 7 and 3 of 4) are constants in `ForecastCalculator`.

**One typical session** (0.13.1). Someone who trains every few days for an hour has a low daily mean, so on the last day the pace rule alone would call a goal late that one training finishes. The typical session is the **median of the whole days with progress above zero** (all whole days known, not only the 7-day window), **plus today's progress so far when it is above zero**; with an even count the lower of the two middle values (the cautious one). A challenge that is `LATE` or `NO_PROGRESS` and whose remaining amount is at most that session becomes `WITHIN_REACH`. Without any whole day above zero and without progress today there is no typical session and the flag stays.

**Unrealistic and today.** What is already made today counts as one more day in the "k best days" test (it shows what can be done in a day, even if the day is not over), so a big day today can lift a goal out of `UNREALISTIC`.

**Known cost:** the forecast needs the whole snapshot history of every listed challenge, so each
`/api/challenges` call (the page polls it every minute) loads all of it. At today's size (about two rows per
challenge and day) this is cheap; virtual challenges run for months, so it is to be watched.

## Available challenges

Version 0.11.0 (owner's decisions of 21 December 2026): a reminder about the Garmin **badge** challenges the owner
has not joined. Only `badgeChallenge/available?includeExclusive=true` is read ([garmin/integration.md](../garmin/integration.md#challenge-endpoints-verified)):
no virtual trails, no weekly step challenge. The application only reads; joining stays with the owner in Garmin
Connect and nothing is ever written to the Garmin account.

- **Reading.** After the three joined lists, in the same synchronisation, at most **every 6 hours**
  (`sweat-deadline.sync.available-interval`, counted from the latest run that attempted it, `available_status` `OK` or `FAILED`, so a failing endpoint is not
  retried more often than a working one). A run that was
  not due leaves `available_status` null; one that stops after a refusal records `SKIPPED`. The result is stored
  in the same transaction as the other lists.
- **Table `available_challenge`** (migration V9), apart from `challenge`: such a challenge has no progress and is not
  tracked. One row per Garmin uuid: name, badge key, category, unit, goal, dates (as in `challenge`),
  `listed` (offered by the latest **successful** read), `first_seen_at`, `last_seen_at` and `hidden_at`.
- **Reminders** are the rows that are `listed`, not hidden, not ended (`end_date` before today) and with no
  `challenge` row of source `BADGE` for the same uuid. Hence:
  - **joined:** the challenge appears in `non-completed`, becomes a row of `challenge` as always and drops out of the
    reminders (also while Garmin still lists it as available); no duplicate is ever made;
  - **ended or gone from Garmin's list:** `listed` becomes false, the row stays;
  - **failed or unreadable read:** nothing changes, the list stays as it was; the joined challenges are never touched,
    because the two tables are independent.
- **"Not interested"** sets `hidden_at`. A hidden challenge is never listed again, in the application or in the e-mail,
  whatever the following synchronisations read. The owner sees the hidden ones ("Ukryte") and can **restore** one.
- **Views** (`AvailableView`): a running challenge has `daysRunning`, `daysLeft`, `requiredPerDay` (`goal / daysLeft`
  if joined today) and `plannedPerDay` (`goal / all days`), so the cost of waiting is visible; an upcoming one has
  `daysToStart`. They are ordered running first, then by start date.
- **Garmin health:** the fourth source `AVAILABLE`, warned about after two failed reads in a row like the others
  ([above](#garmin-health)); the reads are at least 6 hours apart even while failing, so the warning appears about
  6-12 hours after the first failure, not on the next synchronisation. The e-mails word it as "nowe wyzwania do dołączenia".
- **E-mail:** the morning one only ([reports/morning-email.md](../reports/morning-email.md#content)).
- **Not verified:** whether `available` returns the exclusive (Connect+) challenges with `includeExclusive=true` and
  whether it lists challenges before they start; the first read in the cluster shows it and the owner compares the
  list with Garmin Connect.

## Not stored for the MVP

Activities (read on demand to explain a day's progress; the activity list may
contain duplicates of one workout recorded by two sources).

## Status

Implemented in roadmap step 3 and tested against a stubbed Garmin with the anonymised samples;
run against the owner's real account on 17 December 2026: 18 of the 31 challenges the Garmin
Connect page shows were synchronised and matched it; the rest is an open question in
[garmin/integration.md](../garmin/integration.md#status).
