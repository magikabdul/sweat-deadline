# Evening e-mail report

Optional second e-mail of the day. Delivery, the once-a-day rule, retries, the recorded state, the
[wait for the watch](morning-email.md#waiting-for-the-watch) (here: an upload within 2 hours) and the
synchronisation before sending are shared with the [morning e-mail](morning-email.md); this file
holds only what differs.

## Delivery and switch

- Sent at **21:00 Europe/Warsaw** (`REPORT_EVENING_CRON`), the owner's choice.
- **On by default**; `REPORT_EVENING_ENABLED=false` stops the scheduled send. A manual
  `POST /api/report?kind=EVENING` still sends it (that is also how it is tested), and sent before
  21:00 it takes the place of that day's scheduled one.
- Sent every day, also when there is nothing to report, so that a missing e-mail means a fault.

## Fresh data

The e-mail is about today, so the morning synchronisation is not enough: the data is stale
("nieaktualne dane" in the subject, a warning naming the time of the last read) when the last
successful read started more than **one hour** before. The warnings about Garmin sources that stopped working
([Garmin health](../domain/challenges.md#garmin-health)) are the same as in the morning e-mail, the [watch check warning](../domain/challenges.md#the-watch-check-warning) included. Only what the watch has already sent to
Garmin counts; the e-mail says so.

## Content

`day(today)`, `current()` and `endedWeeks()` of `ChallengeQueryService`, so the weekly step challenge is hidden once
Steps Podium is earned.

1. Warnings, when there are any.
2. **Today**: progress per challenge since the last reading of yesterday, qualified as in the morning
   e-mail when it also holds earlier days; a challenge with no reading of an earlier day counts from
   today's first reading and says so (`≥`), and its zero is listed as an incomplete reading; other
   zeros counted only. Finished challenges have no progress line; the ones finished that day are named
   ("Zaliczone"), earlier ones are not mentioned. Then newly joined challenges.
   Nothing is called missed: the day is not over.
3. **Step ranking**, as in the [morning e-mail](morning-email.md#content).
4. **At risk tomorrow**: running, unfinished challenges with a pace that end today or tomorrow,
   that will be behind plan tomorrow if nothing more is done (progress below the planned amount by
   the start of tomorrow), **or that the [finish forecast](../domain/challenges.md#finish-forecast) flags**
   (late or no progress; a goal called unrealistic or "within reach" of one typical session is never on the list, whatever else would put it there; owner's decision of 21 December 2026). Each shows its
   forecast line too. Each with what it asks for from tomorrow (the last day: today), what is
   left and until when.

The subject says how many are at risk.
