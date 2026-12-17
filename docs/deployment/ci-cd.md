# CI/CD

Workflows in `.github/workflows/`, modelled on the owner's smart-home services.

| Workflow      | Trigger                                   | What it does                                        |
|---------------|-------------------------------------------|-----------------------------------------------------|
| `CI.yml`      | push to `main` and `feature/**`, manual   | `mvn package` (UI + tests), Discord notification    |
| `sonar.yml`   | push to `main`, pull requests             | tests with JaCoCo, SonarCloud analysis, quality gate; the SonarQube Cloud GitHub App comments the gate status on each pull request |
| `release.yml` | GitHub release created, manual            | sets version from the tag, pushes image to Docker Hub |

## Tests and Docker

`mvn package` runs the `*IT` integration tests against PostgreSQL 17 started by
[Testcontainers](https://java.testcontainers.org/) (image `postgres:17-alpine`), so a Docker
engine is required wherever the build runs. GitHub's `ubuntu-latest` runners have Docker
preinstalled and Testcontainers uses it without configuration; locally, Docker Desktop (or any
Docker engine) must be running. Garmin is never called by tests: a stub HTTP server in the test
sources answers with the anonymised samples.

## Sonar

The project is kept at zero open Sonar issues, not only a passing quality gate (see CLAUDE.md).
Rules that do not fit are switched off in `pom.xml` (`sonar.issue.ignore.multicriteria`), each
with a comment why: Sonar reads `*.sql` as Oracle PL/SQL, so its PL/SQL rules are ignored for
the PostgreSQL migrations in `src/main/resources/db/migration/`.

## Required repository secrets

| Secret               | Used by       | Notes                                   |
|----------------------|---------------|-----------------------------------------|
| `SONAR_TOKEN`        | `sonar.yml`   | SonarCloud project `magikabdul_sweat-deadline`, organization `cholewa` |
| `DOCKERHUB_USERNAME` | `release.yml` | Docker Hub user                         |
| `DOCKERHUB_TOKEN`    | `release.yml` | Docker Hub access token                 |
| `DISCORD_WEBHOOK`    | `CI.yml`      | optional; without it no message is sent |

## Releases

Create a GitHub release with a tag such as `1.0.0`. The image is published as
`magikabdul/sweat-deadline:1.0.0` and `magikabdul/sweat-deadline:latest`.

## Repository rules

- `main` accepts changes only through pull requests; only **squash** merge is allowed;
  force pushes and deletion of `main` are blocked, with no bypass. The ruleset is kept in the
  GitHub settings of the repository (`protect-main`).
