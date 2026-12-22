# sweat-deadline

Full-stack application that tracks the Garmin Connect challenges of its owner, stores a daily
snapshot of their progress and sends a morning e-mail (7:00, Europe/Warsaw) with yesterday's
progress and a plan for today, and an optional evening one (21:00) with today's progress and what is
at risk tomorrow. Single deployable: Spring Boot backend serving the React UI.

## Working rules

- Code, comments, commit messages and all documentation are in **English**. Conversation with
  the owner is in **Polish**.
- Never guess facts about the owner's environment (cluster, database host, mail server, Garmin
  account). Ask, and record the answer in the matching `docs/` file.
- Keep documentation current in the same change as the code. Each `docs/` file covers one
  domain; add a new file rather than growing one file past its domain.
- Every new secret goes into `k8s/secret.template.yaml` in the same change, with a placeholder and
  a note where its value comes from. Never read `k8s/secret.yaml` and never ask for its values.
- The repository is **public**: no e-mail addresses, IP addresses, hosting or account details of the
  owner anywhere in it, including commit messages and pull requests.
- A step the owner has to run by hand is given as one complete, paste-ready command.
- `main` is protected: work on `feature/**` branches, merge by squash through a pull request.
- Every controller method, exception handlers included, returns `Mono<ResponseEntity<T>>`, where
  `T` is the response model (`ChallengeView`, `List<ChallengeView>`, `ProblemDetail`); a streamed
  body is `Mono<ResponseEntity<Flux<T>>>`. Never a bare `Mono<T>`, `Flux<T>` or `ResponseEntity<T>`.
- No nested code in operator lambdas. A lambda passed to `map`, `flatMap`, `filter`,
  `onErrorResume`, `subscribe` and the like (Reactor or `Stream`) is a method reference or one
  plain call; a stream pipeline, a builder chain, a ternary operator, an `if` or a `{ }` block
  inside it goes into a named private method:
  `.map(this::byStartDate)`, not `.map(views -> views.stream().sorted(...).toList())`.
- No `if` / `else if` chains. Map a value to a result with a `switch` expression (pattern
  matching for types, `case null, default` for a value that may not resolve), a stream, or a
  method on the enum. Early-return guard clauses are fine.
- No magic numbers where the framework or the JDK has a constant: `HttpStatus.FORBIDDEN`,
  `HttpStatus.TOO_MANY_REQUESTS`, `HttpHeaders.RETRY_AFTER`, `MediaType.APPLICATION_JSON`, not
  `403`, `429` or string literals.
- Sonar stays clean: a change leaves no open Sonar issue, minor ones and tests included, not only a
  passing quality gate. Fix the code; a rule that does not fit this project (such as the Oracle
  PL/SQL rules on the PostgreSQL migrations) is switched off in `pom.xml` with a comment why,
  never left open or marked in the Sonar UI.

## Definition of done

A change is done only when it runs in the cluster, not when it is merged. One change is **one pull
request**: code, the image tag in `k8s/sweat-deadline.yaml` (the version to be released right after
the merge) and all documentation, written as it will be true after the deployment. No separate
deployment or documentation pull request. Every change ends with:

1. UI changes: the interface shown to the owner and their remarks applied **before** the merge.
2. After the owner's merge: that version released through `release.yml` (version chosen by the
   assistant, the owner told), pipeline and Docker Hub image checked.
3. Only after the image is checked: that version deployed to the cluster (`kubectl --context home`)
   and checked: pod ready, health UP, the changed behaviour exercised, logs free of errors and
   private data.

Procedure, rollback and the pinned-tag rule: [docs/deployment/ci-cd.md](docs/deployment/ci-cd.md#release-and-deploy).
Every action on the live system (database, DNS, `kubectl apply`, release) is announced to the owner
and waits for their yes; one approval covers only the action named.

## Stack

Java 21, Spring Boot 4.2.0, WebFlux (Project Reactor), R2DBC + PostgreSQL, Flyway (JDBC only for
migrations), Spring Mail, Lombok. Frontend: React 19 + TypeScript + Vite 8 in `frontend/`, built
by `frontend-maven-plugin` into `target/classes/static`. Maven, single module.

## Commands

| Task                        | Command                                    |
|-----------------------------|--------------------------------------------|
| Full build with tests       | `mvn package`                              |
| Backend tests only          | `mvn test -Dskip.npm -Dskip.installnodenpm` |
| Run the jar                 | `java -jar target/sweat-deadline-*.jar`    |
| UI dev server (proxy /api)  | `cd frontend && npm run dev`               |
| UI tests with coverage      | `cd frontend && npm test`                  |
| UI lint                     | `cd frontend && npm run lint`              |

Tests run with the `test` profile (`src/test/resources/application-test.yml`): no SMTP, no
scheduled jobs. Unit and slice tests (`*Test`) need no database; integration tests (`*IT`) start
PostgreSQL 17 with Testcontainers (Docker must be running) and a stubbed Garmin
(`src/test/java/.../support/`) - tests never call the real Garmin.

## Layout

- `src/main/java/cloud/cholewa/sweatdeadline/` - backend, one package per domain
  (`status`, `garmin`, `challenge`, `report`).
- `src/main/resources/db/migration/` - Flyway migrations `V<n>__<description>.sql`.
- `frontend/` - React UI.
- `tools/garmin-login/` - Python login tool run by the owner on their computer (Garmin MFA login,
  writes tokens outside the repository); not part of the build.
- `.github/workflows/` - `CI.yml`, `sonar.yml`, `release.yml`.
- `k8s/` - Kubernetes manifests (all in `sweat-deadline.yaml`);
  `secret.template.yaml` is the only place that defines the secrets.
- `docs/` - domain documentation, index below.

## Documentation index

Read only the file for the domain you are working on.

| Topic                                   | File                                                        |
|-----------------------------------------|-------------------------------------------------------------|
| Architecture, modules, data flow        | [docs/architecture/overview.md](docs/architecture/overview.md) |
| Garmin Connect access, MFA, tokens      | [docs/garmin/integration.md](docs/garmin/integration.md)    |
| Challenge model and daily snapshots     | [docs/domain/challenges.md](docs/domain/challenges.md)      |
| Streaks and badges (not challenges)     | [docs/domain/badges.md](docs/domain/badges.md)              |
| Morning e-mail report, delivery rules   | [docs/reports/morning-email.md](docs/reports/morning-email.md) |
| Evening e-mail report                   | [docs/reports/evening-email.md](docs/reports/evening-email.md) |
| REST API                                | [docs/api/rest.md](docs/api/rest.md)                        |
| Frontend                                | [docs/frontend/overview.md](docs/frontend/overview.md)      |
| CI/CD, Sonar, Docker Hub, secrets       | [docs/deployment/ci-cd.md](docs/deployment/ci-cd.md)        |
| Kubernetes, database, domain            | [docs/deployment/kubernetes.md](docs/deployment/kubernetes.md) |
| Database backup and restore             | [docs/deployment/backup.md](docs/deployment/backup.md)      |
| Credentials: template and rules         | [docs/deployment/credentials.md](docs/deployment/credentials.md) |
| Roadmap and open questions              | [docs/roadmap.md](docs/roadmap.md)                          |
