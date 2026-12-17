# REST API

Base path `/api`, JSON, served on port 8080 by WebFlux.

| Method | Path          | Response                                   | Notes             |
|--------|---------------|--------------------------------------------|-------------------|
| GET    | `/api/status` | `{"application": "...", "version": "..."}` | used by the UI    |

Actuator (port 8081): `/actuator/health`, `/actuator/health/liveness`,
`/actuator/health/readiness`, `/actuator/info`, `/actuator/prometheus` (Micrometer Prometheus registry).

Planned endpoints (Garmin login, challenges, history) are added here with their implementation.
