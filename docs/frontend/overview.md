# Frontend

- React 19 + TypeScript, built with Vite 8, source in `frontend/src`.
- Lint: `oxlint` (`npm run lint`), run by Maven in every build.
- Tests: Vitest + Testing Library in jsdom, `src/**/*.test.tsx` (`npm test`), run by Maven in the
  `test` phase; the lcov report feeds SonarCloud.
- `npm run build` writes straight into `../target/classes/static`, so the jar serves the UI.
- Development: `npm run dev` on port 5173, `/api` proxied to `http://localhost:8080`.
- Maven (`frontend-maven-plugin`) installs Node.js (version in `pom.xml`, `node.version`) into
  `frontend/node`; CI needs no Node.js setup step.

Planned views: challenges of the month with progress and required pace, daily history, and the state
of the Garmin connection.
