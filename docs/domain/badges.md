# Streaks and badges

Version 0.13.0 (owner's decisions of 22 December 2026). Garmin badges that are **not challenges** and have a target:
streaks (thirty nights of good sleep) and totals (a hundred yoga sessions). The application reads them and shows them
in the view "Serie i odznaki"; the owner chooses which ones to follow, and only those go into the morning e-mail. The
application only reads: badges are earned in Garmin Connect. Endpoints and fields:
[garmin/integration.md](../garmin/integration.md#badges-that-are-not-challenges). All numbers below are illustrative.

## What is offered

A badge is **worth following** when it has a target (`badgeTargetValue` above 0) and
- it is **not earned yet** and has a progress (`badgeProgressValue` set), or
- it is **earned and repeatable** (`badgeTypeIds` has 3): a streak that starts again, such as `sleep_30_days`.

Left out: one-time badges (no target, no progress), and badges whose key starts with `challenge_` or `virtual_`, which
duplicate the challenge lists. An earned badge that is not repeatable is done and disappears from the offer.

## Reading

- `GarminSource.BADGE_PROGRESS`, read by `BadgeSync` inside every synchronisation **about once a day**
  (`sweat-deadline.sync.badge-progress-interval`, `20h`), counted from the latest run that attempted it
  (`badge_progress_status` `OK` or `FAILED`, so a failing endpoint is not hammered); a run where it was not due leaves
  the status null, one that stops after a refusal of the challenge lists or of the list of challenges not joined (403,
  429) records `SKIPPED`.
- Why 20 hours and not 24: the interval is counted from the start of the latest attempt, so with 24 hours the 06:40
  run of the next day starts a moment too early and the read slips to a later run, drifting later every day, possibly
  past the 07:00 e-mail. With 20 hours it stays in the 06:40 run, right before the morning report (the 23:45 run is
  only 17 hours later and never reads).
- Requests: `badge/available` and `badge/earned`, one each, plus `badge/detail/v3/{badgeId}` for each **followed earned
  repeatable** badge (at most 10, the longest followed first): the lists carry no current progress for an earned
  badge, only `detail` has it. An earned badge that is not followed has an unknown progress.
- It **never fails the run**: any failure of the read or of the write (Garmin's answer, a row the database refuses) is
  recorded in the run (`badge_progress_error_code`; `INTERNAL` when it was not Garmin's), changes nothing that was
  stored and does not touch the challenges. The write is one transaction of its own, so a refused row leaves nothing
  half written. It is a Garmin health source like the others: two failed reads in a
  row raise the warning "serie i odznaki" ([challenges.md](challenges.md#garmin-health)). Unlike a failing challenge list it does **not** leave the challenges
  old: the banner is calm (`info`) and neither the page nor the e-mail calls the challenge data stale or incomplete
  because of it (`GarminSource.leavesChallengesOld`).

## Storage

Table `badge` (migration V10), one row per Garmin badge id: name, key, category, unit, `target`, `progress` (null while
unknown) and `progress_read_at`, `repeatable`, `earned_number` and `earned_date`, `listed` (listed by the latest
successful read; a badge Garmin no longer offers is kept, not shown), and the owner's choices `tracked_at` and
`hidden_at`. The choices are written only by their own statements (`BadgeRepository`), so a synchronisation never
overwrites them. Following a badge also undoes "not interested"; hiding stops following. Migration V10 adds
`badge_progress_status` and `badge_progress_error_code` to `sync_run`.

## The owner's choices

The view lists three groups ([frontend/overview.md](../frontend/overview.md)): **followed**, **to choose from** (by
category, the closest to the target first) and **hidden**. Following an earned badge shows its progress only after the
next read (up to a day), because `detail` is asked only for followed badges.

## Morning e-mail

One section "Serie i odznaki" with **one line** (morning only): up to three followed badges with a
known progress, the closest to their target first, for example `😴 Thirty Good Nights: 9 z 30 dni (30%) · …`.
It is left out when nothing is followed or no followed badge has a progress yet
([reports/morning-email.md](../reports/morning-email.md)).

## Earned badges in the e-mails

A followed badge is named when the application **first sees it earned** (`badge.earned_seen_at`, set when the read shows
a first or a later `earnedDate` or a higher `earnedNumber`), in the first e-mail that goes out after that: "Zdobyte od
rana" in the evening one, "Zdobyte od wieczornego e-maila" in the morning one. Garmin's earned date has no time and the
read is at most every 20 hours, so going by the date would name a badge twice or never
([reports/morning-email.md](../reports/morning-email.md#what-counts-as-earned-since-the-last-e-mail)).

## Open

- How fresh the progress is (one read a day shows what Garmin had at that moment).
- Whether the counter of a repeatable badge restarts after it is earned: `badgeProgressValue` is shown as Garmin gives it.
- A warning that a streak is about to break (option C) is not built.
