# CI/CD

Workflows in `.github/workflows/`, modelled on the owner's smart-home services.

| Workflow      | Trigger                                   | What it does                                        |
|---------------|-------------------------------------------|-----------------------------------------------------|
| `CI.yml`      | push to `main` and `feature/**`, manual   | `mvn package` (UI + tests), Discord notification    |
| `sonar.yml`   | push to `main`, pull requests             | tests with JaCoCo, SonarCloud analysis, quality gate |
| `release.yml` | GitHub release created, manual            | sets version from the tag, pushes image to Docker Hub |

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
