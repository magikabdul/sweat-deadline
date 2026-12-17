# Morning e-mail report

## Delivery

- Sent every day at **07:00 Europe/Warsaw**.
- Over SMTP with implicit TLS (port 465 by default).
- Sender and recipient addresses come from the Kubernetes Secret. They are never written in this
  repository, which is public.
- An evening summary is a possible second e-mail, switched on by configuration; not part of the MVP.
- The recipient address is configuration, not code.
- SMTP credentials come from a Kubernetes Secret (`MAIL_*` variables, see README).

## Content (planned)

The data comes from `ChallengeQueryService` (package `challenge`, see
[../api/rest.md](../api/rest.md)): `day(yesterday)` for point 1, `current()` (already sorted by
risk) for point 2, `syncState()` for point 3. The morning synchronisation runs at 06:40, so the
report has fresh data. Only a delta with `fullDay: true` (`COMPLETE`, `FROM_START`) is
"yesterday's progress". The others are reported with their qualification: `NO_DATA` as "no data",
never as zero; `NOT_CLOSED` as "at least X, the evening reading is missing" (the rest appears in
today's figure); `SPANS_DAYS` as "X since `baseAt`" (includes earlier days); `BASELINE` as "tracking
started"; `PARTIAL` as "X since `baseAt`". If `syncState().stale` or `loginNeeded`, say so first.

1. Yesterday: progress made per challenge, challenges completed, challenges joined. ("New
   challenges available" needs the `available` list, not read yet - roadmap after the MVP.)
2. Today: per active challenge the required pace, ordered by risk of not finishing.
3. Warnings: challenges that can no longer be finished, Garmin login expired, sync failures.

## Open questions

- SMTP host name of the mailbox (the owner provides it at deployment time).
