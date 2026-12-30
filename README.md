# sweat-deadline

[![CI](https://github.com/magikabdul/sweat-deadline/actions/workflows/CI.yml/badge.svg)](https://github.com/magikabdul/sweat-deadline/actions/workflows/CI.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=magikabdul_sweat-deadline&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=magikabdul_sweat-deadline)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=magikabdul_sweat-deadline&metric=vulnerabilities)](https://sonarcloud.io/summary/new_code?id=magikabdul_sweat-deadline)

![GitHub Release Date - Published_At](https://img.shields.io/github/release-date/magikabdul/sweat-deadline?style=plastic)
![GitHub Release](https://img.shields.io/github/v/release/magikabdul/sweat-deadline?style=plastic)
[![Docker Image Size](https://img.shields.io/docker/image-size/magikabdul/sweat-deadline/latest?style=plastic&logo=docker)](https://hub.docker.com/r/magikabdul/sweat-deadline)
[![Docker Pulls](https://img.shields.io/docker/pulls/magikabdul/sweat-deadline?style=plastic&logo=docker)](https://hub.docker.com/r/magikabdul/sweat-deadline)

---

![GitHub top language](https://img.shields.io/github/languages/top/magikabdul/sweat-deadline?style=plastic)
![Java](https://img.shields.io/badge/java-21-yellow?style=plastic)
![SpringBoot](https://img.shields.io/badge/SpringBoot-4.2.0-blue?style=plastic)
![React](https://img.shields.io/badge/React-19-61dafb?style=plastic&logo=react)
![Vite](https://img.shields.io/badge/Vite-8-646cff?style=plastic&logo=vite)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=magikabdul_sweat-deadline&metric=coverage)](https://sonarcloud.io/summary/new_code?id=magikabdul_sweat-deadline)
[![Lines of Code](https://sonarcloud.io/api/project_badges/measure?project=magikabdul_sweat-deadline&metric=ncloc)](https://sonarcloud.io/summary/new_code?id=magikabdul_sweat-deadline)

![GitHub issues](https://img.shields.io/github/issues/magikabdul/sweat-deadline?style=plastic)
![GitHub contributors](https://img.shields.io/github/contributors/magikabdul/sweat-deadline?style=plastic)
![GitHub pull requests](https://img.shields.io/github/issues-pr-raw/magikabdul/sweat-deadline?style=plastic)

![GitHub last commit](https://img.shields.io/github/last-commit/magikabdul/sweat-deadline?style=plastic)
![GitHub commit activity](https://img.shields.io/github/commit-activity/m/magikabdul/sweat-deadline?style=plastic)

---

# Description

sweat-deadline keeps an eye on the Garmin Connect challenges you have joined. Garmin shows the
current state of a challenge, but not what changed since yesterday and not what you still have to
do each day to finish on time. This application:

- reads the active challenges and their progress from Garmin Connect,
- stores a daily snapshot, so it can tell what is new every day,
- keeps the data fresh by itself: it reads Garmin again when your watch has uploaded something new,
- shows the challenges of the month in a web UI,
- sends a morning e-mail at 7:00 with only what deserves attention today (what can still be saved, what is
  close to done), and an optional one at 23:00 with the badges earned and the progress made that day.

> **Status:** the features above are built - see [docs/roadmap.md](docs/roadmap.md).

# Tech stack

| Layer    | Technology                                                          |
|----------|---------------------------------------------------------------------|
| Backend  | Java 21, Spring Boot 4.2.0, WebFlux (Project Reactor), R2DBC, Flyway |
| Database | PostgreSQL                                                          |
| Frontend | React 19, TypeScript, Vite 8 - bundled into the same jar            |
| Mail     | Spring Mail over SMTP                                               |
| Delivery | GitHub Actions, SonarCloud, Docker Hub, Kubernetes                  |

# Usage

## Build

```shell
mvn package
```

Maven installs its own Node.js into `frontend/node`, builds the UI into
`target/classes/static` and packages one jar. No local Node.js is needed. The integration tests
start PostgreSQL in Docker (Testcontainers), so Docker must be running.

## Run locally

```shell
java -jar target/sweat-deadline-0.0.1-SNAPSHOT.jar
```

- UI and API: <http://localhost:8080> (`GET /api/status`, `GET /api/challenges`, [all endpoints](docs/api/rest.md))
- Actuator: <http://localhost:8081/actuator/health>

For UI work run `npm run dev` in `frontend/`; Vite proxies `/api` to the backend on port 8080.

## Configuration

| Variable            | Default                       | Purpose                     |
|---------------------|-------------------------------|-----------------------------|
| `DATABASE_HOST`     | `localhost`                   | PostgreSQL host             |
| `DATABASE_PORT`     | `5432`                        | PostgreSQL port             |
| `DATABASE_NAME`     | `sweat-deadline`              | Database name               |
| `DATABASE_USERNAME` | `sweat-deadline`              | Database user               |
| `DATABASE_PASSWORD` | _(empty)_                     | Database password           |
| `DATABASE_SSL_MODE` | `prefer`                      | `disable`, `prefer`, `require` ... |
| `MAIL_HOST`         | _(empty)_                     | SMTP server of the mailbox  |
| `MAIL_PORT`         | `465`                         | SMTP port (implicit TLS; the cluster sets 587 with STARTTLS) |
| `MAIL_USERNAME`     | _(empty)_                     | SMTP user and sender        |
| `MAIL_PASSWORD`     | _(empty)_                     | SMTP password               |
| `MAIL_RECIPIENT`    | _(empty)_                     | who gets the morning e-mail |
| `REPORT_CRON`       | `0 0 7 * * *`                 | morning e-mail (Europe/Warsaw) |
| `REPORT_EVENING_ENABLED` | `true`                   | send the evening e-mail |
| `REPORT_EVENING_CRON` | `0 0 23 * * *`              | evening e-mail (Europe/Warsaw) |
| `APP_URL`           | _(empty)_                     | UI address linked from the e-mail |
| `GARMIN_TOKEN_ENCRYPTION_KEY` | _(empty)_           | AES key of the stored Garmin tokens ([credentials](docs/deployment/credentials.md)) |
| `GARMIN_BOOTSTRAP_TOKENS` | _(empty)_               | token file of `tools/garmin-login`, imported once |
| `SYNC_MORNING_CRON` | `0 40 6 * * *`                | morning synchronisation (Europe/Warsaw) |
| `SYNC_EVENING_CRON` | `0 45 23 * * *`               | evening synchronisation (Europe/Warsaw) |

## Docker

Images are published to [Docker Hub](https://hub.docker.com/r/magikabdul/sweat-deadline) by the `release`
workflow when a GitHub release is created: `magikabdul/sweat-deadline:<tag>` and `:latest`.

## Kubernetes

The application is designed for a private home cluster and has no login of its own, so do not
expose it to the internet. Manifests live in `k8s/`; credentials are applied from a file that is never
committed - see [docs/deployment/credentials.md](docs/deployment/credentials.md).

# Documentation

Detailed documentation lives in [docs/](docs/README.md), split by domain.
[CLAUDE.md](CLAUDE.md) is the entry point for AI tools.
