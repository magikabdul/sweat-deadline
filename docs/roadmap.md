# Roadmap

1. **Repository and skeleton** - build, UI bundling, CI, Sonar, release, docs. _(done)_
2. **Garmin spike** - login with MFA, tokens, reading challenges; compare the official and the
   unofficial API; document the endpoints in [garmin/integration.md](garmin/integration.md). _(done: the official
   API has no challenges; Java can refresh tokens and read challenges with a plain HTTP client)_
3. **Challenges backend** - database model, synchronisation, daily snapshots, required pace.
   _(done: REST API in [api/rest.md](api/rest.md), model and delta rules in
   [domain/challenges.md](domain/challenges.md); tested against a stubbed Garmin, the check against
   the real account belongs to step 4)_
4. **Deployment** - manifests, database, daily backup, DNS, release `0.1.0`, first synchronisation
   against the real Garmin account (hand-over of the tokens, `GET /api/sync`). Moved forward by
   the owner: every change is released and deployed, so the running application comes first.
   See [deployment/kubernetes.md](deployment/kubernetes.md). _(done: 0.1.0 runs in the cluster and the first
   synchronisation matched Garmin Connect for 18 challenges; 0.2.0 since 18 December reads all 31 challenges
   ([garmin/integration.md](garmin/integration.md#status)); open: a backup restore test)_
5. **UI** - challenges of the month, "what is new today", history. The interface is shown to the
   owner and their remarks are applied before the merge; then release and deployment. _(done: 0.3.0 runs in
   the cluster since 18 December; views and decisions in [frontend/overview.md](frontend/overview.md))_
6. **Morning e-mail** at 07:00 ([reports/morning-email.md](reports/morning-email.md)); then release
   and deployment. This completes the MVP. _(done: 0.4.0 runs in the
   cluster since 19 December; the scheduled 07:00 send was seen on 20 December)_

Each step ends with its own release and cluster deployment, see the definition of done in
[deployment/ci-cd.md](deployment/ci-cd.md#definition-of-done).

## After the MVP

To be discussed in detail once the MVP works:

- Evening summary as an optional second e-mail, with automatic retries of a failed send. _(done: 0.5.0,
  [reports/evening-email.md](reports/evening-email.md); moved to 23:00 and reduced to the badges earned and the
  progress made in 0.14.0, together with a morning e-mail of only what deserves attention)_
- Data fresh by itself: watch check and refresh on change, e-mails waiting for the watch; toasts and
  denser views. _(0.6.0; see [domain/challenges.md](domain/challenges.md#automatic-refresh))_
- Weekly step challenge: show the place in the ranking, since what counts is the podium and not the
  step count (the owner's rule, 20 December 2026). _(done: 0.7.0, see
  [domain/challenges.md](domain/challenges.md#weekly-step-challenge); Garmin's player field names are
  checked after the deployment)_
- The page refreshes itself, and the weekly ranking gets its final result on the day after the week (owner's
  requests, 20 December 2026). _(done: 0.8.0, see [frontend/overview.md](frontend/overview.md#refreshing) and
  [domain/challenges.md](domain/challenges.md#final-result); Garmin's answer for ended weeks is still to be
  verified on a real week)_
- Login to the application; a precondition for any access from outside the home network.
- Forecast of the finish date at the current pace, "at risk" flag. _(done: 0.9.0, see
  [domain/challenges.md](domain/challenges.md#finish-forecast); the real challenges' forecasts are checked after the
  deployment)_
- Warning when the Garmin access stops working: a banner and an e-mail warning that name the source and the last
  good read, and tell a login, a refusal and a changed answer apart (owner's request, 21 December 2026).
  _(done: 0.10.0, see [domain/challenges.md](domain/challenges.md#garmin-health); open: a changed answer for the
  ended weeks is not detected)_
- Warning for a failing light watch check, added to the Garmin health warning: banner and e-mails say the refresh is
  only hourly (owner's request, 21 December 2026). _(done: 0.12.0, see
  [domain/challenges.md](domain/challenges.md#the-watch-check-warning); a real failing check cannot be provoked in the
  cluster, so it is covered by tests only)_
- Focused e-mails (owner's decisions of 30 December 2026): the morning one only what deserves attention today (what can
  still be saved, what is close to done, badges earned after the evening e-mail, the new challenges as one line), the
  evening one at 23:00 only the badges earned and the progress made that day, with a shorter wait for the watch so that
  every attempt ends before midnight. _(done: 0.14.0, see [reports/morning-email.md](reports/morning-email.md) and
  [reports/evening-email.md](reports/evening-email.md))_
- Suggested workout that counts towards several challenges at once.
- Reminder about badge challenges not joined yet, read from `badgeChallenge/available` only (no virtual trails and
  no weekly step challenge), repeated daily, in the morning e-mail only, with a "not interested" action that hides a
  challenge for good (owner's decision, 21 December 2026). _(done: 0.11.0, see
  [domain/challenges.md](domain/challenges.md#available-challenges); the list is checked against Garmin Connect
  after the deployment, and whether `available` honours `includeExclusive` and lists upcoming challenges is open)_
- Spike on Garmin's badges that are not joined challenges, such as the sleep streaks. _(done, 21 December 2026, see
  [garmin/integration.md](garmin/integration.md#badges-that-are-not-challenges): they can be read; the owner chose
  option B, a "Streaks and badges" view with progress plus a line in the morning e-mail; built in 0.13.0, see below)_
  - Gate: 0.12.1 checked that the application's own token reads the badge endpoints on `connectapi.garmin.com`
    (all three answered 200, 22 December 2026).
  - Streaks and badges (owner's decisions of 22 December 2026): a view "Serie i odznaki" and one line in the morning
    e-mail. The lists are read once a day; the owner **chooses** which badges to follow ("Śledź") after seeing what is
    on offer, and hides those they cannot do ("Nie interesuje mnie"); only the followed ones go into the e-mail (up to
    three, the closest to their target). The progress of an earned repeatable badge is read through `detail` only
    while it is followed. _(done: 0.13.0, see [domain/badges.md](domain/badges.md); open: freshness of the progress and
    whether a repeatable counter restarts after earning, to be seen in the real data)_
  - Not built, option C: a warning that a streak is about to break needs to be known whether the night just ended is
    already counted and what breaks a streak.
- Streaks and a monthly summary.
- Discord alert when a challenge is at risk. The owner's `notification-service` accepts messages
  only over the smart-home RabbitMQ, so this needs broker credentials or a separate webhook.
