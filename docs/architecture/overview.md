# Architecture overview

## Shape

One Spring Boot application, one Docker image, one Kubernetes deployment.

```
Garmin Connect ──(HTTPS)──> garmin ──> challenge ──> PostgreSQL
                                                          │
                                   React UI <── REST API ─┤
                                                          │
                              SMTP <── report (07:00)
```

## Modules (packages under `cloud.cholewa.sweatdeadline`)

| Package     | Responsibility                                                       | Status   |
|-------------|----------------------------------------------------------------------|----------|
| `status`    | `GET /api/status` - application name and version for the UI          | done     |
| `garmin`    | Access to both Garmin APIs, token storage and refresh                | planned  |
| `challenge` | Challenge model, daily snapshots, "what changed today", pace math    | planned  |
| `report`    | Morning e-mail: content, template, scheduling                        | planned  |

## Technical choices

- **Reactive stack:** WebFlux and R2DBC end to end; blocking calls (none planned) would have to
  run on `Schedulers.boundedElastic()`.
- **Flyway** runs over JDBC at startup; the application itself uses only R2DBC.
- **Scheduling:** Spring `@Scheduled` with cron in the `Europe/Warsaw` zone (the image sets
  `TZ=Europe/Warsaw`). One replica, so no distributed lock is needed.
- **Database:** local PostgreSQL 17, see [kubernetes.md](../deployment/kubernetes.md#database).
- **Ports:** 8080 application and UI, 8081 actuator (health probes, Prometheus).
- **UI** is served from `classpath:/static` by the same application - no separate web server.
