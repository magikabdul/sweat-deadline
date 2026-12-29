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
  `POST /api/sync` answers 202 (the run takes a few seconds), 409 and 429 in turn.

## Decisions of the owner (18 December 2026)

- The interface is in **Polish**, including the challenge names (Garmin's are English).
- Look: calm panel, light or dark by the system setting, side menu, full-width content, Garmin-style
  badges (a progress ring around the sport's glyph). Logo: a drop in front of "sweat**deadline**" over
  a bar that is almost at the finish line.

## Decisions of the owner (20 December 2026)

- Compact challenge cards, at most four in a row (the owner works at 2560x1440).
- "Today and yesterday" as tiles, at most three in a row.
- Every action of the user answers with a toast in the bottom right corner; nothing covers or blurs
  the page. Each toast has a bar at its bottom edge: it counts down to the close, or keeps running
  while something is still going on.

## Finish forecast (0.9.0)

Cards and the history header show one line under the progress, from `forecast` (`format/forecast.ts`):
"Prognoza: cel 29 gru, 2 dni przed końcem" (green), "Zagrożone: przy obecnym tempie cel dopiero 5 sty,
5 dni po terminie", and "Zagrożone: brak postępu w ostatnich dniach" (red, bold), "Nierealne: potrzeba … dziennie, a tyle nie padało
przez wystarczająco wiele dni — cel praktycznie nie do zrobienia" and "Za mało danych na prognozę" (grey), "W zasięgu: wystarczy jeden aktywny dzień" (green; the remainder fits one typical day) and, for a challenge with no progress at all after three quarters of its time, "Nierealne: brak postępu od początku wyzwania" (grey). Jumpy units add
"(orientacyjnie)". Challenges without a forecast show no line. A challenge whose forecast is `UNREALISTIC` is not "to catch up":
its chip says "Nierealne" (grey, ring and bar grey too) and it sits in its own group "Nierealne". The groups of the challenges page, and the counters above them, come in this order (0.13.1): "Na dobrej drodze", "Do nadrobienia", "Pozostałe", "Nierealne", "Zaliczone". The rules are in
[../domain/challenges.md](../domain/challenges.md#finish-forecast).

## Refreshing

The page keeps itself up to date (owner's request, 20 December 2026). While the tab is visible it loads its
data again **every minute** (`useRefreshTick.ts`), and **at once** when the owner returns to the tab
(`visibilitychange`, window `focus`); a hidden tab asks for nothing. The requests go to the application's own
API only and never cause a call to Garmin.

A reload is quiet: `useAsync` keeps what is shown, so there is no loading line, no toast and no jump of the
scroll position; a failed one keeps the data too. `App` asks for the synchronisation state first and every
view loads again with each answer; a manual synchronisation refreshes the state the same way.

Toasts: `components/Toasts.tsx` (`useToast`); the manual synchronisation (`manualSync.ts`) follows the run it
started and reports what changed or why it failed, 409 and 429 in plain words.

## Views

Routing is hash based (`#/`, `#/miesiac/2026-11`, `#/dzis`, `#/wczoraj`, `#/nowe`, `#/wyzwanie/{id}`, `#/garmin`).

| View | Data | Notes |
|------|------|-------|
| Challenges | `GET /api/challenges?month=`, `GET /api/sync` | month picker; summary tiles with the last synchronisation and the watch's data time; groups by pace status; ring, progress bar with a marker for where one should be today, required pace per day. The weekly step challenge instead shows "Na podium" / "Poza podium" (grouped with those on track / to catch up), place and steps, below the podium a bar towards the 3rd place, and the steps missing or the lead; an ended week says "wynik końcowy" or "stan z ostatniego odczytu, wynik jeszcze nieostateczny"; its history tiles show the place, the gap and for an ended week whether it is final, without a goal line |
| Today and yesterday | `GET /api/days/{today\|yesterday}` | a tile per challenge still waiting for progress that day (finished and one-time ones are left out; the weekly step challenge stays, it has no step goal): delta honest about `DeltaQuality` (below) and the total of that day; earned, joined, ending; the day's last synchronisations, earlier ones folded |
| New challenges | `GET /api/available-challenges`, `POST .../{id}/hide`, `POST .../{id}/restore` | "Nowe wyzwania" (the menu shows how many wait). Garmin badge challenges not joined, in two groups: "Już trwają" (every day of delay raises the pace: "Dołączając dziś: … dziennie (na starcie: …)") and "Startują wkrótce" ("Start za 12 dni"). Each card has **"Nie interesuje mnie"**: it hides the challenge for good and a toast says "Ukryto „…". Nie wróci ani w aplikacji, ani w e-mailu."; the folded **"Ukryte (n)"** lists them with **"Przywróć"**. Empty: "Brak nowych wyzwań do dołączenia." The page says that joining happens in Garmin Connect and that the application only reads. `npm run dev:mock` serves it (`MOCK_AVAILABLE=empty` for the empty state) |
| Streaks and badges | `GET /api/badges`, `POST .../{id}/track`, `.../untrack`, `.../hide`, `.../restore` | "Serie i odznaki" ([badges.md](../domain/badges.md)). Three groups: **"Śledzone"** (in the morning e-mail, up to three of them), **"Do wyboru"** (by Garmin category, the closest to the target first) and the folded **"Ukryte (n)"**. A card shows the name, "12 dni z 30 dni (40%)" with a progress bar, how often a repeatable badge was earned and, while its progress is not known, that it appears after following, at the next read. Buttons: **"Śledź"** and **"Nie interesuje mnie"**, on a followed one **"Przestań śledzić"**, on a hidden one **"Przywróć"**; a toast says what changed. Empty: "Brak serii i odznak do pokazania." `npm run dev:mock` serves it (`MOCK_BADGES=empty` for the empty state) |
| History | `GET /api/challenges/{id}/history` | tiles, cumulative chart (SVG, no library), table of days with their data quality |
| Garmin and synchronisation | `GET /api/sync`, `POST /api/sync` | the button (disabled while a run goes), the watch's data time and a pause of the refresh, connection, last and last successful run |

A banner over every view warns about every entry of `problems` (one banner each, [Garmin
health](../domain/challenges.md#garmin-health)), and about `stale` when there is none. Red when the owner must act
(`LOGIN`: log in again; `CHANGED`: Garmin's answer changed, the code needs a fix), yellow when Garmin only refuses
for now (`REFUSED`), and a calm grey-blue (`info`) for `WATCH`: the watch check does not work, so progress refreshes
only hourly (or, while the automatic synchronisations are paused too, `syncBackoffUntil`, the automatic refresh is paused until then). The `stale` banner is
shown beside a `WATCH` banner but not beside a list problem. It names what does not work and the last good read, links to the synchronisation view (which
repeats the problems) and disappears by itself once the source reads well; it cannot be dismissed (owner's decision:
the point is a lasting signal). `npm run dev:mock` shows each situation with `MOCK_PROBLEM=login|refused|changed|many|watch|watch-limited`. The list of challenges not joined is a source of its own ("nowe wyzwania do dołączenia"), and so are the streaks and badges ("serie i odznaki").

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
