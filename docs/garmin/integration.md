# Garmin Connect integration

## Two sources

| Source | Access | Used for |
|--------|--------|----------|
| [Personal API](https://developer.garmin.com/gc-developer-program/personal/personal-faq/) (official) | API key created by the owner in Garmin Connect | activities and health data |
| Garmin Connect web/mobile endpoints (unofficial) | login with e-mail, password and MFA code | challenges and their progress |

The owner accepted this split. Challenges are the core of the application and the official API does
not document them; a user
[reported 404](https://forums.garmin.com/developer/fit-sdk/f/discussion/448264/personal-api-request-for-read-only-badge-challenge-endpoints)
for the challenge endpoints there in November 2026, without an answer from Garmin. The spike checks
this again: if the official API serves challenges, the unofficial source is dropped.

## Personal API

- The key is exchanged for an access token valid 24 hours; there are no refresh tokens, a new token
  is requested with the key.
- The key expires after at most one year, so the application has to warn before that date.
- It is meant for personal use, not for applications with many users.

## Unofficial endpoints

- Reference client: [python-garminconnect](https://github.com/cyberjunky/python-garminconnect),
  which has methods for badge, ad-hoc and virtual challenges and supports MFA.
- Garmin changed its login in March 2026 and broke older clients; login attempts can be rejected
  with HTTP 429. Log in rarely and reuse the stored tokens.
- Garmin can change or block these endpoints at any time; the integration must fail loudly
  (log, UI banner, e-mail note) instead of silently reporting zero progress.
- Requests are kept to a minimum: one synchronisation a few times a day, no polling loops.
- The first login is done with a small command-line tool on the owner's computer: it asks for the
  e-mail, password and MFA code and receives tokens. Only the tokens reach the application, which
  stores them encrypted and refreshes them. The password never leaves the owner's computer except
  to Garmin.

## Data to read

To be filled in by the spike: endpoints, request/response samples and field meanings for
joined challenges, their goals, dates and per-user progress.

## Open questions

- Token lifetime and whether a plain Java HTTP client can refresh tokens and read challenges.
- Which endpoints expose daily progress versus only the current total.
