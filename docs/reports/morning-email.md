# Morning e-mail report

Code: package `report`; schema in `src/main/resources/db/migration/V3__report_delivery.sql`.

## Delivery

- Sent every day at **07:00 Europe/Warsaw** (`REPORT_CRON`), in Polish, as HTML with a plain text
  alternative.
- SMTP: port **587 with required STARTTLS**, login with user and password (set by the Deployment;
  the only encrypted port the mail server offers).
- Sender is the sending mailbox (`MAIL_USERNAME`), recipient `MAIL_RECIPIENT`; both come from the
  Kubernetes Secret ([../deployment/credentials.md](../deployment/credentials.md)) and are never
  written in this repository, which is public.
- A second, optional e-mail goes out in the evening: [evening-email.md](evening-email.md). The rules
  below about delivery, state and synchronisation hold for both kinds.

### Once a day

The day and kind (`MORNING`, `EVENING`) are claimed in the table `report_dispatch` (unique on both,
migration `V4`; the former `report_delivery` is no longer used and will be dropped in a later
release) before anything is sent, so a restart at 07:01 or a second pod during a rolling update
sends nothing. A delivery is
`SENDING`, `SENT` or `FAILED` with an `errorCode`: `NOT_CONFIGURED` (no host, sender or recipient),
`AUTHENTICATION`, `SEND_FAILED`, `COMPOSE_FAILED`, `INTERRUPTED` (the application stopped while
sending; marked at the next start, after 10 minutes).

### Retries

A send that failed with `SEND_FAILED` is tried again by itself twice: 10 minutes after the failure
and 20 minutes after the next one (`sweat-deadline.report.retry-delays`; checked every minute, only
on the report's own day, so it survives a restart). The other errors are not retried, as another
attempt would fail the same way or, for `INTERRUPTED`, might send a second copy. A mail server that
times out after accepting the message can, rarely, lead to a duplicate.

A report missed because the application was not running at its hour is not sent later.
`POST /api/report` sends today's report unless it was sent already
([../api/rest.md](../api/rest.md)); it is also how a test e-mail is sent. Sent before 07:00, it takes
the place of that day's scheduled report.

The state is visible at `GET /api/report` (the latest delivery of each kind) and in the log. The log and the
database hold only the code and the exception types, never the mail server's message, which may
contain addresses.

### Waiting for the watch

A **scheduled** e-mail that is due checks the watch's
[last upload](../garmin/integration.md#last-watch-upload). Unless it is recent enough, the report
waits up to 30 minutes (`watch-wait`), checking every 5 minutes (`watch-poll`), and then sends
anyway with a warning that the watch has sent nothing new since that time.

| E-mail | Recent enough (owner's decision) |
|--------|----------------------------------|
| morning | within 9 hours (`morning-watch-max-age`), i.e. since about 22:00 the evening before |
| evening | within 2 hours (`evening-watch-max-age`) |

When the upload time cannot be read there is no waiting; that includes a failing or paused watch check, so such a
check never delays the e-mail by the 30 minutes. The e-mail then carries the
[watch check warning](../domain/challenges.md#the-watch-check-warning) once the check has failed twice in a row. A manual send never waits. The day is
claimed after the wait, so the once-a-day rule and the retries are unchanged. Each e-mail names the
time of the watch's data ("Dane z zegarka z ...").

### Fresh data

The morning synchronisation runs at 06:40. Before sending, the report synchronises again unless a
synchronisation started within the last 10 minutes and the watch has not uploaded since the last
successful one, and waits at most 2 minutes. Whatever happens,
the e-mail goes out. When Garmin was not read **on the day of the report**, the subject says
"nieaktualne dane" and the e-mail starts with a warning naming the time of the last read
(`stale: true` in the delivery). A Garmin source that stopped working ([Garmin health](../domain/challenges.md#garmin-health):
a needed login, a refusal or a changed answer, with the time of its last good read) is a warning too, worded as in
the application's banner (the watch check one says progress refreshes only about hourly, or that the automatic refresh is paused when Garmin limits the requests; it never makes the data "nieaktualne"), and then the "partial last run" warning is left out as redundant.

## Content

The data comes from `ChallengeQueryService`: `day(yesterday)`, `current()` (sorted by risk) and
`syncState()` and `endedWeeks()`, so the weekly step challenge is hidden once Steps Podium is earned, as in the UI.
Challenge titles and icons are the UI's (`ChallengeTitles` mirrors `frontend/src/format/names.ts`).

1. Warnings, when there are any.
2. **Today's plan** (owner's decision: the ones behind in full, the rest short):
   - behind: a card each with today's required amount, progress bar, progress and planned
     percentage, what is left and until when;
   - on track: one line each with today's required amount;
   - "Nierealne, nie do nadrobienia": one line each for the challenges whose goal the
     [forecast](../domain/challenges.md#finish-forecast) calls unrealistic. They are in no other list and are
     not counted in the subject's "do nadrobienia";
   - under each card and line the [finish forecast](../domain/challenges.md#finish-forecast) when there is one:
     "Prognoza: cel 29 grudnia, 2 dni przed końcem", or in red "Zagrożone: ..." when the challenge is flagged
     (late, no progress), in grey "Nierealne: ..." when its goal is practically out of reach ("Nierealne: brak postępu od początku wyzwania" when nothing was made at all), "W zasięgu: wystarczy jeden aktywny dzień" when one typical session finishes it (not flagged); nothing when there are too few days to tell;
   - without a measurable pace and not started yet: counted only; finished ones are not mentioned.
3. **Step ranking** ("Ranking kroków", both e-mails; only while the weekly step challenge is not hidden):
   - an ended week first ([final result](../domain/challenges.md#final-result)): place and steps, the lead or
     what was missing to the podium, and "wynik końcowy" or "stan z ostatniego odczytu, wynik jeszcze
     nieostateczny". It is listed while it is not final (at most 3 days), and once final: in the evening e-mail
     of that day and the morning e-mail of the next;
   - the running week: place and steps, the steps missing to the podium or the lead over the 4th place, days
     left.

   That challenge is in no other list: not behind, not on track, not at risk, not counted
   ([challenges.md](../domain/challenges.md#weekly-step-challenge)).
4. **Yesterday**: progress per challenge still open at the end of that day; then challenges ended
   without their goal ("can no longer be finished") and newly joined (yesterday or found this morning).
   Finished challenges (earned by that day or at their goal) are left out entirely; the weekly step
   challenge stays, it has no step goal. A week of steps is never listed as ended without its goal: its result
   is in the step ranking section.

Only a delta with `fullDay: true` is shown as yesterday's progress. The others are qualified:

| Quality | In the e-mail |
|---------|---------------|
| `COMPLETE`, `FROM_START` | the value; zeros are only counted ("Bez postępu") |
| `NOT_CLOSED` | "co najmniej X", the evening reading is missing |
| `SPANS_DAYS` | "≈ X", includes earlier days since the base reading |
| `PARTIAL` | "≥ X", counted from the first reading |
| any of the three with 0 | named as no progress in an incomplete reading |
| `BASELINE` | named as first reading |
| `NO_DATA` | named as no data, never as zero |

One-time challenges never have readings and are left out of the per-challenge lines.

5. **"Wyzwania, do których nie dołączyłeś"** (morning only, since 0.11.0; owner's decision of 21 December 2026), after the
   step ranking and before "Yesterday": the Garmin badge challenges not joined and not hidden
   ([challenges.md](../domain/challenges.md#available-challenges)), **every day** while they are available. Nothing is
   shown when there are none. The evening e-mail never mentions them.
   - "Już trwają – każdy dzień zwłoki podnosi potrzebne tempo" first, each with its goal, the end and the days left, and
     "Trwa od 17 dni. Dołączając dziś potrzebujesz 21,4 km dziennie zamiast 9,7 km na starcie." (the cost of waiting);
   - then "Startują wkrótce" with "Start za 14 dni.";
   - a note that joining happens in Garmin Connect and that an unwanted challenge is hidden in the application
     ("Nowe wyzwania", "Nie interesuje mnie"). A hidden challenge never appears here again.
   A failing read of this list is a [Garmin health](../domain/challenges.md#garmin-health) warning like any other;
   while it fails the section shows the list as last read.
6. **"Serie i odznaki"** (morning only, since 0.13.0), after the offers: **one line** with up to three streaks and
   badges the owner follows ([badges.md](../domain/badges.md)), the closest to their target first, for example
   `😴 Thirty Good Nights: 9 z 30 dni (30%) · 🧘 Hundred Yoga Sessions: 40 z 100 aktywności (40%)`
   (illustrative). Left out when nothing is followed or no followed badge has a known progress. The evening e-mail never
   mentions it.

## Sample and tests

`ReportComposerTest` writes samples from invented data to `target/report-sample/`
(`report.html`, `report.txt`, `evening.html`, `evening.txt`). `ReportDeliveryIT` sends through a fake SMTP server (GreenMail).
