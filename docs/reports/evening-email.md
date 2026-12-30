# Evening e-mail report

Optional second e-mail of the day. Delivery, the once-a-day rule, retries, the recorded state, the
[wait for the watch](morning-email.md#waiting-for-the-watch) (here: an upload within 2 hours) and the
synchronisation before sending are shared with the [morning e-mail](morning-email.md); this file
holds only what differs.

## Delivery and switch

- Sent at **23:00 Europe/Warsaw** (`REPORT_EVENING_CRON`), the owner's choice of 30 December 2026 (it was 21:00).
- **On by default**; `REPORT_EVENING_ENABLED=false` stops the scheduled send. A manual
  `POST /api/report?kind=EVENING` still sends it (that is also how it is tested), and sent before
  23:00 it takes the place of that day's scheduled one.
- Sent every day, also when there is nothing to report ("Dziś bez odznak i bez postępu."), so that a missing e-mail
  means a fault.

## Timing

The evening e-mail goes out close to midnight, and a retry is made only on the report's own day
([morning-email.md](morning-email.md#retries)), so every attempt has to fall before midnight. The worst case with
the defaults:

| Step | Latest time |
|------|-------------|
| scheduled send, then the wait for the watch (`evening-watch-wait`: 15 minutes, not the morning's 30) | 23:15 |
| synchronisation before sending (`sync-timeout`: 2 minutes) | 23:17 |
| first retry after a send failure (10 minutes later) | 23:27 |
| second retry (20 minutes after that) | 23:47 |

The day-closing synchronisation runs at 23:45 ([challenges.md](../domain/challenges.md#closed-days)); a send does not
wait for it and a send in progress is not disturbed by it: the e-mail reads what is stored. The e-mail therefore says
"Stan na HH:mm" and that the final result of the day is in the application. With a 30-minute wait the second retry would
fall at 00:02 and be lost, which is why the evening e-mail waits less. `ReportTimingTest` fails when the shipped
defaults let an attempt fall past midnight.

## Fresh data

The e-mail is about today, so the morning synchronisation is not enough: the data is stale
("nieaktualne dane" in the subject, a warning naming the time of the last read) when the last
successful read started more than **one hour** before. The warnings about Garmin sources that stopped working
([Garmin health](../domain/challenges.md#garmin-health)) are the same as in the morning e-mail, the [watch check warning](../domain/challenges.md#the-watch-check-warning) included. Only what the watch has already sent to
Garmin counts; the e-mail says so.

## Content

Only **the badges earned that day and the progress made that day** (owner's decision of 30 December 2026; the section
"at risk tomorrow", the step ranking, the new challenges and the streak line are gone, the morning e-mail has what
needs attention). `day(today)` and `syncState()` of `ChallengeQueryService` and `BadgeService`, gathered in
`ReportSources`; the weekly step challenge is hidden once Steps Podium is earned.

1. Warnings, when there are any.
2. **"Zdobyte od rana"**: the challenges and followed streaks and badges the application first saw as earned since the
   previous e-mail went out, normally the morning one ([morning-email.md](morning-email.md#what-counts-as-earned-since-the-last-e-mail)).
   A followed badge is read at most every 20 hours, so it can be named a day after it was earned; it is named once.
3. **"Postęp dziś"**: progress per challenge since the last reading of yesterday, qualified as below when it
   also holds earlier days; a challenge with no reading of an earlier day counts from today's first reading and says so
   (`≥`), and its zero is listed as an incomplete reading; other zeros are counted only. Finished challenges have no
   progress line, and one-time challenges never have readings, so they are left out. Nothing is called missed: the day is
   not over.
4. When nothing is earned and nothing made: "Dziś bez odznak i bez postępu."
5. The closing note: "Stan na 22:58 – liczy się to, co zegarek zdążył zsynchronizować z Garminem. Końcowy wynik dnia
   jest w aplikacji („Dziś i wczoraj”)." What is made or earned after the e-mail is not lost: the application shows it,
   and the morning e-mail names a badge first seen after this one.

The subject counts them: "2 odznaki, ruch w 3 wyzwaniach", or "bez odznak i bez postępu".

Only a delta with `fullDay: true` is shown as the day's exact progress. The others are qualified:

| Quality | In the e-mail |
|---------|---------------|
| `COMPLETE`, `FROM_START` | the value; zeros are only counted ("Bez postępu") |
| `NOT_CLOSED` | "co najmniej X", the evening reading is missing |
| `SPANS_DAYS` | "≈ X", includes earlier days since the base reading |
| `PARTIAL` | "≥ X", counted from the first reading |
| any of the three with 0 | named as no progress in an incomplete reading |
| `BASELINE` | named as first reading |
| `NO_DATA` | named as no data, never as zero |
