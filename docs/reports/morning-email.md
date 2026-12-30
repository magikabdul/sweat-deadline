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
waits up to 30 minutes (`watch-wait`; 15 for the evening e-mail, `evening-watch-wait`, so that it and its retries end
before midnight), checking every 5 minutes (`watch-poll`), and then sends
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

The morning e-mail holds only **what deserves attention today** (owner's decision of 30 December 2026; it used to
carry yesterday's progress and the whole plan, which the evening e-mail now covers). The data comes from
`ChallengeQueryService` (`day(yesterday)`, `current()`, `syncState()`, `endedWeeks()`), `AvailableChallengeService`
and `BadgeService`, gathered once in `ReportSources`, so the weekly step challenge is hidden once Steps Podium is
earned, as in the UI. Challenge titles and icons are the UI's (`ChallengeTitles` mirrors
`frontend/src/format/names.ts`).

1. Warnings, when there are any. The ones about Garmin access that stopped and about stale data stay in both
   e-mails.
2. **"Zdobyte od wieczornego e-maila"**, when there is something: the challenges and followed badges the application
   **first saw as earned** after the previous e-mail went out ([how it is told](#what-counts-as-earned-since-the-last-e-mail)).
   The evening e-mail could not name them, and the morning one has no "yesterday" section to catch them.
3. **"Do uratowania dziś"**: the challenges behind plan that can still be saved with what is needed today, a card
   each (today's required amount, progress bar, progress and planned percentage, what is left and until when, the
   [finish forecast](../domain/challenges.md#finish-forecast)). Not among them: a goal the forecast calls unrealistic
   (nothing to save) and one "within reach" (it is close to done, below).
4. **"Prawie gotowe"**: running challenges close to done that are missing something: "W zasięgu: wystarczy jeden
   aktywny dzień" (the remainder fits one typical session), or at least 90% done with three days or fewer to go. Each
   says what is missing and until when.
5. One counting line for everything else: "Na dobrej drodze: 2. Poza zasięgiem: 5 (lista w aplikacji)." The challenges on
   plan and the unrealistic ones are never listed (nothing to do today); a part with a zero count is left out.
   Challenges not started yet and ones without a measurable pace are not mentioned. Finished ones are not mentioned.
6. "Wczoraj zakończone bez celu": challenges that ended yesterday without their goal, one line, when there are any. A
   week of steps is never listed as ended without its goal: its result is in the step ranking.
7. **Step ranking** ("Ranking kroków"; only while the weekly step challenge is not hidden): an ended week first
   ([final result](../domain/challenges.md#final-result)): place and steps, the lead or what was missing to the podium,
   and "wynik końcowy" or "stan z ostatniego odczytu, wynik jeszcze nieostateczny"; listed while it is not final (at most
   3 days) and in the morning e-mail after it became final. The **running** week only while its podium is within reach:
   the owner is on the podium, or the steps missing to it are no more than the days left bring at the pace of the week so
   far. Otherwise there is nothing to do about it today. The evening e-mail has no ranking.
8. **"Nowe wyzwania"** (since 0.11.0, one line since 0.14.0): the Garmin badge challenges not joined and not hidden
   ([challenges.md](../domain/challenges.md#available-challenges)), as one line with the count, how many already run
   and the nearest start: "40 do wyboru, w tym już trwających: 3. Najbliższy start 1 stycznia: „Winter Steps”." The full
   list is in the application ("Nowe wyzwania", where an unwanted challenge is hidden with "Nie interesuje mnie"); the
   e-mail says so and that joining happens in Garmin Connect. Nothing when there are none. A failing read of this list is
   a [Garmin health](../domain/challenges.md#garmin-health) warning like any other.
9. **"Serie i odznaki"** (since 0.13.0): **one line** with up to three followed streaks and badges, the closest to their
   target first ([badges.md](../domain/badges.md)), for example
   `😴 Thirty Good Nights: 9 z 30 dni (30%) · 🧘 Hundred Yoga Sessions: 40 z 100 aktywności (40%)` (illustrative). Left out
   when nothing is followed or no followed badge has a known progress.

The subject counts what to save and what is close to done ("do uratowania: 2, prawie gotowe: 1"), or says "wszystko
zgodnie z planem".

## What counts as earned since the last e-mail

Garmin only says **when the goal was reached**, which can be well before the watch uploaded it (reached at 22:30,
uploaded at 23:40), and a followed badge has only a date. So the e-mails do not go by that time. The synchronisation
records when the application **first saw** a challenge or badge as earned (`earned_seen_at` on `challenge` and `badge`,
migration `V11`; set once, again when a repeatable badge is earned again) and each e-mail names what was first seen after
the **previous e-mail that went out** (the latest `SENT` delivery of either kind, by its `sent_at`). Not the time the
attempt began: an e-mail reads Garmin after it is claimed, so what that very read finds is named by that e-mail and not
again by the next one. Only a read that finishes in the seconds between composing and sending an e-mail is missed. So
every earned challenge or followed badge is named exactly once, in the first e-mail that can know it:

- reached before the evening e-mail but seen after it: in the morning e-mail;
- seen before it: in the evening e-mail only;
- a followed badge read a day late: named once, by the e-mail after the read;
- the previous e-mail failed: the one before it counts, so nothing is lost; before the very first e-mail, everything
  recorded counts.

Rows earned before the column existed, challenges found already earned by the first import, and badges first listed long
after they were earned (more than two days) have no moment and are never named. If the previous e-mail was not the usual
one (it failed), the heading "Zdobyte od wieczornego e-maila" / "Zdobyte od rana" is a little imprecise; the content is
right.

## Sample and tests

`ReportComposerTest` writes samples from invented data to `target/report-sample/`
(`report.html`, `report.txt`, `evening.html`, `evening.txt`). `ReportDeliveryIT` sends through a fake SMTP server (GreenMail).
