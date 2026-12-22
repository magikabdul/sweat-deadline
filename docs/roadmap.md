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
  [reports/evening-email.md](reports/evening-email.md); the first scheduled 21:00 send is still to be seen)_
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
- Suggested workout that counts towards several challenges at once.
- Reminder about badge challenges not joined yet, read from `badgeChallenge/available` only (no virtual trails and
  no weekly step challenge), repeated daily, in the morning e-mail only, with a "not interested" action that hides a
  challenge for good (owner's decision, 21 December 2026). _(done: 0.11.0, see
  [domain/challenges.md](domain/challenges.md#available-challenges); the list is checked against Garmin Connect
  after the deployment, and whether `available` honours `includeExclusive` and lists upcoming challenges is open)_
- Spike on Garmin's badges that are not joined challenges, such as the sleep streaks. _(done, 21 December 2026, see
  [garmin/integration.md](garmin/integration.md#badges-that-are-not-challenges): they can be read; the owner chose
  option B, a "Streaks and badges" view with progress plus a line in the morning e-mail; gate first: 0.12.1 only checks whether the application's token may read the badge endpoints, the view is built after that)_
  - Read: `badge/available` (a few hundred badges, only a small part with progress) and `badge/earned` in one
    request each. A
    repeatable badge that was earned leaves `available`, and `earned` keeps the value from the moment it was
    earned (30 of 30), so the current progress of an earned sleep streak is only in `badge/detail/v3/{badgeId}`,
    one request per badge.
  - Plan for the feature: show the badges in progress from `available` (cumulative and repeatable ones with a target)
    plus the earned repeatable ones with a target (such as the sleep streaks) read through `detail`; a line in the morning e-mail for those. About 4 requests a day
    for the lists plus one per tracked earned badge.
  - Not decided, no warning that a streak is about to break (option C): it needs to be known whether the night
    just ended is already counted and what breaks a streak.
  - Open, to check before or during the implementation: (1) whether the application's own token reads these
    endpoints on `connectapi.garmin.com` (only the web page was observed); (2) how fresh the progress is (one read
    per badge so far: during the day or only after the watch uploads); (3) whether the counter of a repeatable badge
    restarts after it is earned (`sleep_30_days` showed a partial value matching the nights since the earning,
    `sleep_above_75_score_7_days` still the full 7 of 7 shortly after it); (4) whether `available` lists Connect+
    badges without `showExclusiveBadge=true`; (5) which badges the owner wants tracked at all (most are one-time
    without a goal).
- Streaks and a monthly summary.
- Discord alert when a challenge is at risk. The owner's `notification-service` accepts messages
  only over the smart-home RabbitMQ, so this needs broker credentials or a separate webhook.
