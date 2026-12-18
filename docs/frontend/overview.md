# Frontend

- React 19 + TypeScript, built with Vite 8, source in `frontend/src`.
- Lint: `oxlint` (`npm run lint`), run by Maven in every build.
- Tests: Vitest + Testing Library in jsdom, `src/**/*.test.tsx` (`npm test`), run by Maven in the
  `test` phase; the lcov report feeds SonarCloud.
- `npm run build` writes straight into `../target/classes/static`, so the jar serves the UI.
- Development: `npm run dev` on port 5173, `/api` proxied to `http://localhost:8080`.
- Maven (`frontend-maven-plugin`) installs Node.js (version in `pom.xml`, `node.version`) into
  `frontend/node`; CI needs no Node.js setup step.

- Mock API: `npm run dev:mock` serves synthetic data on `/api` (Vite plugin `frontend/mock-server.ts`,
  data in `src/mock/fixtures.ts`), so the UI can be developed without the backend or a Garmin account.
  `POST /api/sync` answers 202, 409 and 429 in turn.

## Decisions of the owner (18 December 2026)

- The interface is in **Polish**, including the challenge names (Garmin's are English).
- Look: calm panel, light or dark by the system setting, side menu, full-width content, Garmin-style
  badges (a progress ring around the sport's glyph). Logo: a drop in front of "sweat**deadline**" over
  a bar that is almost at the finish line.

## Views

Routing is hash based (`#/`, `#/miesiac/2026-11`, `#/dzis`, `#/wczoraj`, `#/wyzwanie/{id}`, `#/garmin`).

| View | Data | Notes |
|------|------|-------|
| Challenges | `GET /api/challenges?month=` | month picker; groups by pace status; ring, progress bar with a marker for where one should be today, required pace per day |
| Today and yesterday | `GET /api/days/{today\|yesterday}` | delta per challenge honest about `DeltaQuality` (below); earned, joined, ending; the day's synchronisations |
| History | `GET /api/challenges/{id}/history` | tiles, cumulative chart (SVG, no library), table of days with their data quality |
| Garmin and synchronisation | `GET /api/sync`, `POST /api/sync` | connection, last and last successful run; the button handles 202, 409 and 429 with `Retry-After` |

A banner over every view warns when `loginNeeded` or `stale`.

## Honesty about data quality

Only `COMPLETE` and `FROM_START` (`fullDay`) are shown as plain numbers. Everything else is worded as
what it is: `IN_PROGRESS` "so far", `NOT_CLOSED` "at least", `SPANS_DAYS` "≈" with a note that earlier days
are included, `PARTIAL` "≥", `BASELINE` "nothing to show" and `NO_DATA` "no data", never zero
(`src/format/labels.ts`, `describeDelta`).

## Units and names

`src/format/units.ts` converts base units for display: metres to km, seconds to hours and minutes, Polish
plural forms for steps, activities, days and likes, `kcal` for active calories, a plain number for `COUNT`
and `NONE`, the raw number with a note for `UNKNOWN`. Polish challenge titles are looked up by Garmin's
badge key without its month suffix (`src/format/names.ts`); an unknown key keeps Garmin's name, so a new
challenge is shown at once and only lacks a translation. Glyphs come from the key or the sport category.
