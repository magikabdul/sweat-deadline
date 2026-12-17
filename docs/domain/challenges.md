# Challenges domain

## Concepts

- **Challenge** - a Garmin Connect challenge the owner has joined: name, kind, goal, unit, start
  and end date.
- **Snapshot** - the progress of every active challenge as read at one synchronisation, stored
  with its timestamp. Daily history comes from snapshots, because Garmin exposes only the current
  running total (verified in the spike, see [../garmin/integration.md](../garmin/integration.md)).
- **Daily delta** - the difference between the last snapshot of a day and the last snapshot of
  the previous day: what was achieved that day, which challenges were joined, completed or
  newly appeared.
- **Required pace** - what is still needed per remaining day to finish on time:
  `(goal - progress) / days left`, including today.

## What Garmin provides

| Kind | Source | Goal | Progress | Dates |
|------|--------|------|----------|-------|
| Garmin challenge, cumulative (`badgeTypeIds` has 4) | `badgeChallenge/non-completed` | `badgeTargetValue` | running total `badgeProgressValue` | yes |
| Garmin challenge, one-time (`badgeTypeIds` has 1, unit 0) | same | none | none; only `badgeEarnedDate` | yes |
| Virtual (expedition) | `virtualChallenge/inProgress` | `badgeTargetValue` | running total | none |
| Ad-hoc (friends) | `adHocChallenge/nonCompleted` + detail | none (ranking) | `totalNumber`, `todayNumber`, `ranking` | yes |
| Available, not joined | `badgeChallenge/available` | `badgeTargetValue` | none | yes |

The join date is not exposed (`joinDateLocal` is always `null`): "joined today" is detected as a
challenge that appears in the joined list and was absent from the previous snapshot.

## Proposed model (for roadmap step 3)

Values are stored in Garmin's base unit (metres, seconds, steps, counts) and converted only for
display. Raw Garmin ids are kept, so unknown values do not break the synchronisation.

**challenge** - one row per Garmin challenge ever seen.

| Column | From | Notes |
|--------|------|-------|
| `id` | generated | |
| `source` | - | `BADGE`, `VIRTUAL`, `ADHOC` |
| `garmin_uuid` | `uuid` | unique with `source` |
| `name` | `badgeChallengeName` / `adHocChallengeName` | |
| `badge_key` | `badgeKey` | null for ad-hoc |
| `kind` | `badgeTypeIds` | `CUMULATIVE`, `ONE_TIME`, `RANKING` (ad-hoc) |
| `category_id` | `challengeCategoryId` / `socialChallengeActivityTypeId` | raw id |
| `unit` | `badgeUnitId` | enum `DISTANCE_M`, `ELEVATION_M`, `SWIM_M`, `ACTIVITIES`, `DAYS`, `STEPS`, `SECONDS`, `LIKES`, `NONE`, `UNKNOWN`; plus raw `unit_id` |
| `goal` | `badgeTargetValue` | numeric; null when there is no measurable goal |
| `start_date`, `end_date` | `startDate`, `endDate` | `LocalDate`; null for virtual challenges |
| `joined` | `userJoined` / presence in a joined list | |
| `first_seen_at`, `joined_seen_at` | synchronisation time | replaces the missing join date |
| `earned_at` | `badgeEarnedDate` | `LocalDateTime`, Garmin local time |
| `ended` | in the `completed` list or `end_date` passed | |

**challenge_snapshot** - one row per joined, running challenge and synchronisation.

| Column | Notes |
|--------|-------|
| `challenge_id`, `synced_at` | unique together |
| `progress` | `badgeProgressValue` or ad-hoc `totalNumber` |
| `today_progress` | ad-hoc `todayNumber`; null otherwise |
| `ranking` | ad-hoc only |
| `earned` | whether `earned_at` was set at that moment |

**sync_run** - `started_at`, `finished_at`, `status` (`OK`, `PARTIAL`, `FAILED`), `error`; makes
broken synchronisations visible instead of showing zero progress.

Derived, not stored: daily delta (last snapshot of a day minus last snapshot of the previous day,
so the first day of a challenge counts from 0), required pace (`goal - progress` over the days
left including today, only for `CUMULATIVE` with dates), and "at risk".

Not stored for the MVP: available challenges (read live for "new challenges you have not joined",
or one table later), activities (read on demand to explain a day's progress; the activity list may
contain duplicates of one workout recorded by two sources).

## Status

Model proposed from real data (spike, December 2026). Tables are created in roadmap step 3.
