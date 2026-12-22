# Architecture overview

## Shape

One Spring Boot application, one Docker image, one Kubernetes deployment.

```
Garmin Connect ──(HTTPS)──> garmin ──> challenge ──> PostgreSQL
                                                          │
                                   React UI <── REST API ─┤
                                                          │
                              SMTP <── report (07:00, 21:00)
```

## Modules (packages under `cloud.cholewa.sweatdeadline`)

| Package     | Responsibility                                                       | Status   |
|-------------|----------------------------------------------------------------------|----------|
| `status`    | `GET /api/status` - application name and version for the UI          | done     |
| `garmin`    | Unofficial Garmin Connect client, encrypted token storage and refresh | done     |
| `challenge` | Challenge model, synchronisation, snapshots, daily delta, pace, REST API | done  |
| `logging`   | Masks host addresses, e-mail addresses and tokens in every log line  | done     |
| `report`    | Morning and evening e-mail: content, layout, SMTP, delivery, retries | done     |

## Technical choices

- **Reactive stack:** WebFlux and R2DBC end to end; the one blocking call, SMTP, runs on
  `Schedulers.boundedElastic()`.
- **Flyway** runs over JDBC at startup; the application itself uses only R2DBC.
- **Scheduling:** Spring `@Scheduled` with cron in the `Europe/Warsaw` zone (the image sets
  `TZ=Europe/Warsaw`): synchronisations at 06:40 and 23:45, the
  [automatic refresh](../domain/challenges.md#automatic-refresh) every 5 minutes in the daytime, the e-mails at 07:00 and 21:00, token keep-alive at 03:15
  ([challenges.md](../domain/challenges.md#schedule)). One replica, so no distributed lock is
  needed; synchronisations are serialised in memory.
- **Time:** one `Clock` bean in `sweat-deadline.zone`; every "day" (snapshots, deltas, pace) is a
  Europe/Warsaw day.
- **Data flow of one synchronisation:** `SyncService` reads Garmin through
  `GarminChallengeClient` (which gets a fresh access token from `GarminTokenService`), then writes
  challenges, snapshots and the `sync_run` in one transaction. `ChallengeQueryService` derives
  deltas and pace from the stored snapshots for the REST API and the e-mail report. Two lists are read apart from the
  challenges and never fail the run: the challenges not joined (`AvailableSync`) and the streaks and badges
  (`BadgeSync`, once a day, [badges.md](../domain/badges.md)); each is recorded in the run for the Garmin health warning.
- **Database:** local PostgreSQL 17, see [kubernetes.md](../deployment/kubernetes.md#database).
  Tables `challenge`, `challenge_snapshot`, `sync_run`, `garmin_token` (migrations `V1`, `V2`), `report_delivery` (`V3`, unused), `report_dispatch` (`V4`); `V5` adds the watch upload to `sync_run`.
- **Ports:** 8080 application and UI, 8081 actuator (health probes, Prometheus).
- **UI** is served from `classpath:/static` by the same application - no separate web server.
