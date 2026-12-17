# Roadmap

1. **Repository and skeleton** - build, UI bundling, CI, Sonar, release, docs. _(done)_
2. **Garmin spike** - login with MFA, tokens, reading challenges; compare the official and the
   unofficial API; document the endpoints in [garmin/integration.md](garmin/integration.md). _(done: the official
   API has no challenges; Java can refresh tokens and read challenges with a plain HTTP client)_
3. **Challenges backend** - database model, synchronisation, daily snapshots, required pace.
   _(done: REST API in [api/rest.md](api/rest.md), model and delta rules in
   [domain/challenges.md](domain/challenges.md); tested against a stubbed Garmin, the check against
   the real account belongs to step 5)_
4. **User-facing part**, two independent pieces:
   - UI: challenges of the month, "what is new today", history;
   - morning e-mail at 07:00 ([reports/morning-email.md](reports/morning-email.md)).
5. **Deployment** - manifests, database, DNS, first release, first synchronisation against the
   real Garmin account (hand-over of the tokens, `GET /api/sync`). This completes the MVP.

## After the MVP

To be discussed in detail once the MVP works:

- Evening summary as an optional second e-mail.
- Login to the application; a precondition for any access from outside the home network.
- Forecast of the finish date at the current pace, "at risk" flag.
- Suggested workout that counts towards several challenges at once.
- Reminder about new challenges not joined yet (needs reading `badgeChallenge/available`).
- Streaks and a monthly summary.
- Discord alert when a challenge is at risk. The owner's `notification-service` accepts messages
  only over the smart-home RabbitMQ, so this needs broker credentials or a separate webhook.
