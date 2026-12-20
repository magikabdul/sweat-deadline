# CI/CD

Workflows in `.github/workflows/`, modelled on the owner's smart-home services.

| Workflow      | Trigger                                   | What it does                                        |
|---------------|-------------------------------------------|-----------------------------------------------------|
| `CI.yml`      | push to `main` and `feature/**`, manual   | `mvn package` (UI + tests), Discord notification    |
| `sonar.yml`   | push to `main`, pull requests             | tests with JaCoCo, SonarCloud analysis, quality gate; the SonarQube Cloud GitHub App comments the gate status on each pull request |
| `release.yml` | GitHub release created, manual            | sets version from the tag, pushes image to Docker Hub (`<version>` and `latest`; the cluster uses only the version tag) |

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

## Definition of done

A change is not done when it is merged. Every change, backend or UI, ends with:

1. **UI changes only:** the interface is shown to the owner (screenshots or a running local build)
   and their remarks are applied **before** the pull request is merged.
2. After the owner's merge: a new version is released through `release.yml` and the pipeline
   and the image on Docker Hub are checked.
3. That version is deployed to the cluster and checked: pod ready, `/actuator/health` UP, the
   changed behaviour exercised against the running application.
4. Documentation matches what runs (`docs/deployment/kubernetes.md` names the deployed version).

Only the owner merges pull requests; nothing is merged or set to auto-merge by the assistant.

## Release and deploy

Versions are semantic (`0.1.0`, `0.2.0`, ...); the tag has no `v` prefix because `release.yml`
uses the tag name as the Maven version and the image tag.

1. The owner merges the pull request of the change. Check that `main` is green (`CI.yml`,
   `sonar.yml`).
2. The version is decided before the pull request, by the assistant (semantic; the owner is told
   which and why). The same pull request sets it as the image tag in `k8s/sweat-deadline.yaml` and
   updates the documentation; there is no separate deployment pull request.
3. Create the release (this triggers `release.yml`):

   ```shell
   gh release create 0.1.0 --repo magikabdul/sweat-deadline --target main --title 0.1.0 --notes "<what changed, in a few lines>"
   ```

4. Wait for the pipeline and check that the image exists:

   ```shell
   gh run list --repo magikabdul/sweat-deadline --workflow release.yml --limit 1
   docker manifest inspect magikabdul/sweat-deadline:0.1.0
   ```

5. Deploy only after the release and the image are checked: between the merge and the
   `kubectl apply` git is ahead of the cluster, and until the image exists nobody may apply the
   manifest. With the owner's yes:

   ```shell
   kubectl --context home apply -f k8s/sweat-deadline.yaml
   kubectl --context home -n krisoo rollout status deployment/sweat-deadline
   ```

6. Check the deployment:

   ```shell
   kubectl --context home -n krisoo get pods -l app=sweat-deadline
   kubectl --context home -n krisoo logs deployment/sweat-deadline --tail=100
   ```

   then open `https://sweat.home.cholewa.dev`, call `GET /api/status` and `GET /api/sync`, and check
   the log for errors and for private data. The management port is not behind the ingress; to read
   `/actuator/health` use `kubectl -n krisoo port-forward deployment/sweat-deadline 8081`.

### Rollback

```shell
kubectl --context home -n krisoo rollout undo deployment/sweat-deadline
kubectl --context home -n krisoo rollout status deployment/sweat-deadline
```

The cluster now runs the previous image while `main` names the newer tag: revert the tag in a
pull request (or fix forward with a new version) so git and the cluster agree again; until then
nobody may `kubectl apply` the manifest from `main`.
Flyway migrations only go forward: a version that added a migration cannot simply be rolled back
to the previous image, which does not know the new schema. So each migration must stay readable
by the previous version (add, do not drop or rename, in one release), and when it does not, the
rollback is the database restore from [backup.md](backup.md) plus the previous image.

## Repository rules

- `main` accepts changes only through pull requests; only **squash** merge is allowed;
  force pushes and deletion of `main` are blocked, with no bypass. The ruleset is kept in the
  GitHub settings of the repository (`protect-main`).
