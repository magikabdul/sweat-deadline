# Garmin Connect integration

Status: spike done (roadmap step 2, December 2026). Everything below marked **verified** was
observed against the owner's real account; values in samples are anonymised and rounded.

## Two sources

| Source | Access | Used for |
|--------|--------|----------|
| [Personal API](https://developer.garmin.com/gc-developer-program/personal/personal-faq/) (official) | API key created by the owner in Garmin Connect | optional: activities and daily summaries |
| Garmin Connect mobile-app endpoints (unofficial) | tokens from a one-time login with e-mail, password and MFA code | challenges and their progress; activities |

**The official API does not serve challenges** (verified from the documentation, December 2026).
Its documented groups are daily summaries and stats (steps, stress, hydration), sleep, activities
(list, details, FIT download), wellness, HRV, VO2 max, heart-rate zones, fitness age, weight,
nutrition, weight goal, menstrual cycle and user settings
([personal-api](https://developer.garmin.com/gc-developer-program/personal/personal-api/),
[connect-personal-api-python](https://github.com/garmin/connect-personal-api-python)). There is
no badge, badge-challenge, ad-hoc or virtual-challenge endpoint. A user
[reported 404](https://forums.garmin.com/developer/connect-iq/i/bug-reports/personal-api-request-for-read-only-badge-challenge-endpoints)
for `/badgechallenge-service/...` on `personal.connectapi.garmin.com` in November 2026; the
request is marked "Acknowledged" with no answer. So the unofficial source is required.

## Personal API

- The key is exchanged for an access token valid 24 hours:
  `POST https://personal.connectapi.garmin.com/personalapitoken-service/personal-api/personal-api-key/token`
  with header `Authorization: ApiKey <key>`. No refresh tokens; a new token is requested with the key.
- The key expires after 30, 90, 180 days or one year (chosen at creation); the application has to
  warn before that date. Garmin also e-mails a reminder a week before.
- Personal use only, not for applications with many users. No rate limits are documented.
- **Not needed for the MVP:** everything the MVP needs, activities included, is readable with the
  unofficial tokens (below). It becomes useful as a fallback for activities if Garmin blocks the
  unofficial client. Creating a key is the owner's decision (open question below).

## Unofficial endpoints

### Login (owner's computer only)

The first login runs with [tools/garmin-login](../../tools/garmin-login/README.md), built on
[python-garminconnect](https://github.com/cyberjunky/python-garminconnect) 0.3.22 (the `garth`
library is deprecated since Garmin changed its login in March 2026). The login is a chain of
SSO strategies that impersonate a browser's TLS fingerprint (`curl_cffi`), with deliberate pauses
against Cloudflare, followed by the MFA step. This is why the login stays in Python on the owner's
computer and is **not** ported to Java. Repeated logins are answered with HTTP 429/427.

The login ends with the exchange of a CAS service ticket for DI OAuth2 tokens at
`https://diauth.garmin.com/di-oauth2-service/oauth/token`. The tool stores only:

```json
{"di_token": "<JWT access token>", "di_refresh_token": "<opaque refresh token>", "di_client_id": "GARMIN_CONNECT_MOBILE_ANDROID_DI_2025Q2"}
```

### Tokens (verified)

| Token | Format | Lifetime |
|-------|--------|----------|
| access (`di_token`) | JWT (RS-signed) with `iat`, `exp`, `client_id`, `scope`, `mfa`, ... | 20-24 hours, varies per issue; always use `exp` |
| refresh (`di_refresh_token`) | base64 of `{"refreshTokenValue": ..., "garminGuid": ...}`, no expiry claim | 30 days from the last refresh, rotated on each refresh (see [Refresh](#refresh)) |

The access token is sent as `Authorization: Bearer <di_token>` to `https://connectapi.garmin.com`.

### Refresh

```
POST https://diauth.garmin.com/di-oauth2-service/oauth/token
Authorization: Basic base64("<di_client_id>:")
Content-Type: application/x-www-form-urlencoded
Accept: application/json

grant_type=refresh_token&client_id=<di_client_id>&refresh_token=<di_refresh_token>
```

The response holds a new `access_token` and possibly a new `refresh_token`; when present, the new
refresh token must replace the old one before anything else happens. Refresh is due when the
access token is within ~15 minutes of `exp`, or after a 401.

Verified with plain `java.net.http.HttpClient` (no TLS impersonation, `User-Agent` of our own):
HTTP 200, and the new access token read challenges at once. The response (values redacted):

```json
{"access_token": "...", "token_type": "...", "refresh_token": "...", "scope": "...", "jti": "...",
 "expires_in": 87529, "refresh_token_expires_in": 2591999}
```

- `expires_in`: lifetime of the new access token; observed 87529 s and, 21 minutes later,
  73461 s (24.3 h and 20.4 h). It is not a constant: schedule refreshes from `exp`.
- `refresh_token_expires_in` = **30 days**, and the refresh token is **rotated on every refresh**.
  Two refreshes 21 minutes apart (the first 10 minutes after the login) both returned
  2591999 s, so **each refresh starts a new 30-day window** (a fixed window would have shrunk).
  The application keeps the chain alive simply by refreshing at least every few days, and must
  never lose the newest refresh token.
- After a rotation the previous refresh token should be treated as dead. Two holders of the same
  token chain (the owner's local file and the application) must not both refresh it.

### Plain Java HTTP client (verified)

Challenge reads work from `java.net.http.HttpClient` (JDK 21, default JSSE TLS, no impersonation):
HTTP 200 both with the mobile-app headers the library sends (`User-Agent: GCM-Android-5.23`,
`X-Garmin-User-Agent`, `X-Garmin-Client-Platform: Android`, ...) and with only `Authorization`
and `Accept`. The library itself sends API reads through plain `requests`, and uses `curl_cffi`
only for the SSO login and (when installed) the token endpoint. Send the mobile-app headers
anyway, to look like the client the token was issued to.

### Challenge endpoints (verified)

All `GET` on `https://connectapi.garmin.com`, JSON arrays. `start` is 1-based for badge and
virtual challenges and 0-based for ad-hoc ones.

| Endpoint | Returns |
|----------|---------|
| `/badgechallenge-service/badgeChallenge/non-completed?start=1&limit=100&includeExclusive=true` | **joined** Garmin challenges that have not ended: running and upcoming, earned or not. Without `includeExclusive=true` the exclusive (Garmin Connect+) challenges are missing, see [Exclusive challenges](#exclusive-challenges) |
| `/badgechallenge-service/badgeChallenge/completed?start=1&limit=20&includeExclusive=true` | joined challenges that **ended** (earned or not), oldest first; paging beyond the first page not verified ([challenges.md](../domain/challenges.md#paging-of-the-completed-list)) |
| `/badgechallenge-service/badgeChallenge/available?start=1&limit=100&includeExclusive=true` | running challenges the owner **has not joined** (`userJoined: false`); read by the application ([reminder](../domain/challenges.md#available-challenges)). The page asks for it with `includeExclusive=true` like for the joined lists, so the application sends it; **not yet verified** that the exclusive (Connect+) ones are then listed, and whether challenges that have not started yet are listed at all (the first read after the 0.11.0 release shows it) |
| `/badgechallenge-service/badgeChallenge/{uuid}` | one challenge, same fields as the lists |
| `/badgechallenge-service/virtualChallenge/inProgress?start=1&limit=100` | joined virtual (expedition) challenges, no dates |
| `/badgechallenge-service/virtualChallenge/available?start=1&limit=100` | virtual challenges not joined |
| `/adhocchallenge-service/adHocChallenge/nonCompleted` | running ad-hoc (friend) challenges |
| `/adhocchallenge-service/adHocChallenge/historical?start=0&limit=20` | ended ad-hoc challenges |
| `/adhocchallenge-service/adHocChallenge/{uuid}` | one ad-hoc challenge with every player's progress |
| `/badge-service/badge/attributes` | dictionaries: units, badge types, categories |

**Joined vs available:** the endpoint decides it, and `userJoined` confirms it. Available entries
have `badgeProgressValue: null`. The completed list is "ended", not "earned".

### Exclusive challenges

The first real synchronisation (17 December 2026) returned 18 challenges while the Garmin Connect
page showed 31. The page itself requests `badgeChallenge/non-completed`, `.../available` and
`.../completed` with the extra parameter **`includeExclusive=true`** (observed in the network log of
the web page, not guessed); the application had called them without it. The missing monthly challenges
("December live activity", calorie burn, body battery, meditation, stress, intense cardio, heart
walking, brisk walking, epic hikes, descents, HRV balance, "Intense December") are the exclusive ones.
The application now sends the parameter on `non-completed` and `completed`.

**Not yet verified:** that these endpoints really return the 12 missing exclusive challenges with the parameter (the 13th missing one is the weekly step challenge, below) (the web
page's own request could not be replayed without its session headers, and reading them is not done).
The check is the first synchronisation after the release: `GET /api/challenges` must list them.
Their units are probably among the rare ones (9 kilocalories, 8 challenges, 10 weeks), which are
stored as `UNKNOWN` with raw numbers until their scale is seen.

### Weekly step challenge

The weekly friend challenge "40K steps" is not an `adhocchallenge-service` challenge: the Garmin Connect
page reads it from `GET /challenge-service/challenge/active` (finished ones from `/previous`). The answer is
`{reasonCode, reasonMessage, challengeDTOs[]}`; a challenge has `challengeId`, `challengeLevelDTO`
(`key` "40K", `expectedStepCount` 40000), `startTimeInTimezone`, `endTimeInTimezone` (the instant after the
last day, e.g. `2026-12-21T00:00:00.0` for a week ending on the 20th), `evalTimeInTimezone`,
`challengeStatusDTO` and `players[]` (`userProfileId`, `totalSteps`, `dailyStepCounts[]`,
`currentRanking`, `isWinner`). Observed in the web page's network log (December 2026); the path on
`connectapi.garmin.com` and the field names there are **not yet verified**.

`GET /challenge-service/challenge/previous` is asked only while an ended week still waits for its
[final result](../domain/challenges.md#final-result) and `challenge/active` no longer lists it. **Its shape and
parameters are not verified**: the application sends none, accepts an object with `challengeDTOs[]` or a bare
array, reads only the awaited `challengeId`s with the fields above, and logs once after a start the **names**
of the fields it got (`Garmin ended ad-hoc challenges answer with ...`), never a value. A failure other than
login, 403 or 429 is only logged and leaves the result marked as not final. Not verified either: whether
`active` keeps listing an ended week, and whether 12:30 is late enough for the settled places.

The owner wants this challenge, but only while the monthly "Steps Podium" challenge is not earned. The
application therefore reads it ([challenges.md](../domain/challenges.md#weekly-step-challenge)): one request
for the owner's profile id (`GET /userprofile-service/socialProfile`, field `profileId` only, no other id is assumed
equal to the players' `userProfileId`; not yet verified either, a missing field fails the read with `BAD_RESPONSE`) to find the owner among `players[]`, then `challenge/active`. The entry is mapped to the
badge-challenge shape (goal = `expectedStepCount`, unit steps, progress = the owner's `totalSteps`, end = last
second of the last day). Of the ranking only the owner's place (`currentRanking`, else counted from the
totals) and the third highest total of the other players are kept
([challenges.md](../domain/challenges.md#weekly-step-challenge)).

The players are read field by field (`userProfileId`, `totalSteps`, `currentRanking`; `isWinner` is not
used), and after a start the application logs once the **names** of the fields a player has
(`Garmin ad-hoc players answer with the fields ...`), never their values, to verify them. A field that is
missing or not a number counts as nothing: no steps, or a place counted from the totals.

### Badge challenge fields (verified)

Sample (anonymised) from `non-completed`:

```json
{
  "uuid": "00000000000000000000000000000001",
  "badgeChallengeName": "December Step Month",
  "badgeKey": "challenge_total_step_300k_2026_12",
  "challengeCategoryId": 4,
  "badgeChallengeStatusId": 2,
  "startDate": "2026-12-01T00:00:00.0",
  "endDate": "2026-12-31T23:59:59.0",
  "badgeUnitId": 5,
  "badgeTargetValue": 300000.0,
  "badgeProgressValue": 75000.0,
  "badgeEarnedDate": null,
  "badgeTypeIds": [4, 6],
  "badgePoints": 2,
  "userJoined": true,
  "joinDateLocal": null,
  "joinable": true,
  "premium": false
}
```

| Field | Meaning |
|-------|---------|
| `uuid` | stable id of the challenge (also `badgeUuid`); `badgeId` is the numeric badge |
| `badgeChallengeName` | English name, not localised |
| `badgeKey` | machine key, e.g. `challenge_total_run_50miles_2026_12`; readable hint of sport and goal |
| `startDate`, `endDate` | local dates without time zone, end at `23:59:59.0`; `null` for virtual challenges |
| `badgeTargetValue` | goal in the unit of `badgeUnitId` |
| `badgeProgressValue` | **current running total** for the owner; `null` when not joined |
| `badgeEarnedDate` | local time the goal was reached; set while the challenge still runs |
| `badgeUnitId` | see units below |
| `badgeTypeIds` | `4` CUMULATIVE (progress towards a total), `1` ONE_TIME (single qualifying activity), `6` LIMITED_SINGLE; virtual challenges have only `4` |
| `badgeChallengeStatusId` | observed: `1` upcoming, `2` running, `4` ended, `6` virtual (no dates) - inferred from data, not from a dictionary |
| `challengeCategoryId` | observed: 1 running, 2 cycling, 3 swimming, 4 steps, 5 walking, 6 yoga, 7 strength, 9 any activity, 12 hiking (virtual), 13 climbing (virtual), 14 Connect features (photos, likes, podium) - inferred from names, no dictionary found |
| `joinDateLocal` | always `null` in the observed data: the join date is not available |
| `userJoined` | `true` in joined lists, `false` in available lists |

Units (`/badge-service/badge/attributes`, values observed in the data):

| `badgeUnitId` | Key | Value is in |
|---------------|-----|-------------|
| 0 | - | no measurable goal (ONE_TIME challenges: target and progress are `0.0`) |
| 1 | `mi_km` | metres (distance) |
| 2 | `ft_m` | metres (elevation, virtual climbs) |
| 3 | `activities` | count of activities |
| 4 | `days` | count of days |
| 5 | `steps` | steps |
| 7 | `seconds` | seconds of activity time |
| 9 | `kilocalories` | active calories (kcal); owner's decision of 18 December 2026 ("December Calorie Burn", goal 8000) |
| 10 | `weeks` | plain count without a unit (`COUNT`); owner's decision of 18 December 2026 ("Intense December", goal 2) |
| 11 | `likes` | count |
| 12 | `yd_m` | metres (swimming) |

Units 6 (`mi`) and 8 (`challenges`) exist in the dictionary but were not seen; their scale is
unverified. Ids 9 and 10 were seen in the owner's data and are mapped by the owner's decision, not
by Garmin's dictionary label (10 is labelled `weeks` there).

ONE_TIME challenges (for example "run 15 km in one go", "walk 3 miles on a weekend") have no
progress: only `badgeEarnedDate` tells whether they are done.

### Badges that are not challenges

Spike of 21 December 2026, read from the owner's Garmin Connect page (`/app/badges`) in a signed-in browser. A replay of
one of the requests from the page without its own headers was answered 403. **Verified with the application's own
Bearer token** (version 0.12.1, a temporary read-only diagnostic that logged only status, number of entries and field
names, 22 December 2026): `badge/available?showExclusiveBadge=true`, `badge/earned` and `badge/detail/v3/{badgeId}?followingLimit=7`
answer **HTTP 200 on `connectapi.garmin.com`**, each with the same field set as in the page. The application reads them
([domain/badges.md](../domain/badges.md)).

| Endpoint | Returns (verified) |
|----------|--------------------|
| `/badge-service/badge/available?showExclusiveBadge=true` | all badges not earned yet: a few hundred entries in one array, no paging (a few hundred KB) |
| `/badge-service/badge/earned` | all earned badges: one array, no paging (a few hundred KB) |
| `/badge-service/badge/detail/v3/{badgeId}?followingLimit=7` | one badge with the current progress, plus friends who earned it |
| `/badge-service/badge/attributes` | dictionaries (types, categories, difficulties, units) |

Also seen in the page's requests, not read: `badge/earned/latest/{profile}` and `badge/leaderboard`.

Fields are the same in the lists and in `detail`: `badgeId`, `badgeKey`, `badgeName`, `badgeCategoryId` (1 activities,
2 running, 3 cycling, 4 challenges, 5 steps, 6 connect_features, 7 health, 8 tacx_multi_stage, 9 diving, 10 golf),
`badgeTypeIds` (1 ONE_TIME, 2 TRAINING_CLASS, 3 REPEATABLE, 4 CUMULATIVE, 5 LIMITED_ANNUAL, 6 LIMITED_SINGLE,
7 SERIES_EVENTS), `badgeUnitId` (same dictionary as for challenges), `badgeTargetValue`, `badgeProgressValue`,
`badgeEarnedDate`, `badgeEarnedNumber` (how many times earned), `badgeLimitCount` (250 or 50 for repeatable ones),
`badgeStartDate`, `badgeEndDate` (only about one in five has it), `badgePoints`, `badgeSeriesId`, `premium`. Personal
fields (`userProfileId`, `displayName`, `fullName`) are in the earned entries and are not needed.

What the lists carry (the numbers below are illustrative, not the owner's):

- `available`: only a small part has a progress (`badgeProgressValue` set), about a third has a target without
  progress, and more than half are one-time badges with no target. Those with a progress are cumulative or
  repeatable (for example 4 of 30 days for `walk_1_mile_30_days`, 12 of 30 for `steps_30day_goal`, 40 of 100 for
  `yoga_100_times`); some are virtual trails already read as virtual challenges. Badges whose key starts with
  `challenge_` or `virtual_` duplicate the challenge lists.
- `earned`: nearly all badges are earned once; repeatable ones (for example `sleep_above_75_score_7_days`,
  `sleep_30_days`, `garmin_coach_graduate`) carry `badgeEarnedNumber` above 1. For a repeatable badge the entry
  shows the value at the moment of the earning (30 of 30), not the current round.
- A repeatable badge that was earned **disappears from `available`** (no id is in both lists), so it has no
  progress in the lists. Its current round is in `detail/v3/{badgeId}`: some days after it was earned,
  `sleep_30_days` showed a partial value equal to the nights since then (consistent with a counter that restarted
  and already includes the night just ended). `sleep_above_75_score_7_days` still showed the full 7 of 7 shortly
  after it was earned, so whether the counter restarts is **not verified**.
- No progress at all: one-time badges (type 1 with `badgeTargetValue: null`, progress `0`), for example `wellness_sleep_8hr`
  ("Well Rested"), `activity_sleep_100_score` ("Mythical Sleep"), `activity_temperature_under32f`; only
  `badgeEarnedDate` says whether they are done.

**Access check (0.12.1) and its outcome.** A temporary read-only diagnostic asked the three endpoints once with the
application's own token and logged only the status, the number of entries and the field names. All three answered 200,
the lists with a few hundred entries each, and `detail` of a repeatable earned badge carried `badgeProgressValue`.
`detail` is asked with `followingLimit=7` (the value the page sends); the friends in its answer are not read. A list
is one answer of a few hundred KB, above the 256 KiB default of the HTTP client, so the shared client allows 4 MiB.
The diagnostic was removed with 0.13.0.

Cost of one read in the application: one request for `available`, one for `earned`, and one `detail` for each earned
badge the owner follows (at most 10), at most once a day. A refusal of these endpoints never marks the token chain as
needing a new login (as for the watch check): the challenge reads decide that. **Not verified:** how fresh the progress
is, whether the counter of a repeatable badge restarts after it is earned, and whether `available` lists Connect+
badges without `showExclusiveBadge=true`; the application always sends it.

### Ad-hoc challenge fields (verified, out of scope)

The owner decided to ignore the ad-hoc challenges of `adhocchallenge-service`: the application does not
read them. Kept here for reference. The weekly "40K steps" challenge is the exception and comes from
`challenge-service` ([above](#weekly-step-challenge)).

Lists carry `uuid`, `adHocChallengeName` (localised, written by the creator), `startDate`,
`endDate`, `socialChallengeStatusId` (`4` ended), `socialChallengeActivityTypeId` (observed `4`
steps, `3` swimming), `userRanking`, `playerCount`, `ownerUserProfileId`. Only the detail endpoint
has progress: `players[]` with `totalNumber`, **`todayNumber`**, `ranking`, `lastSyncTime` and the
other players' names and avatars. There is no goal: ad-hoc challenges are a ranking. The owner had
no running ad-hoc challenge during the spike, so `nonCompleted` was only seen empty.

### Daily progress

Badge and virtual challenges expose **only the current running total**; there is no daily
breakdown and no history endpoint. Daily progress therefore comes from our own snapshots
([../domain/challenges.md](../domain/challenges.md)).

### Activities (verified)

Progress can be explained from activities, read with the same tokens:

- `GET /activitylist-service/activities/search/activities?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD&start=0&limit=N`:
  `activityId`, `activityName`, `activityType.typeKey` (`running`, `treadmill_running`,
  `walking`, `strength_training`, `mobility`, ...), `startTimeLocal`, `distance` (m),
  `duration` (s), `steps`, `calories`, and much more (96 fields). The duration of a strength
  activity matched the progress gain of the strength challenge exactly.
- The list can contain **duplicates** of one workout recorded by two sources (same start minute,
  one without `steps`); deduplicate before summing.
- `GET /usersummary-service/stats/steps/daily/{start}/{end}`: `calendarDate`, `totalSteps`,
  `totalDistance` (m), `stepGoal` per day; explains step challenges.

### Last watch upload

`GET /device-service/deviceservice/mylastused` tells when a device last uploaded to Garmin; the
application reads the field `lastUsedDeviceUploadTime` (epoch milliseconds) and nothing else.

- **Verified** (20 December 2026, version 0.6.0 in the cluster): the path answers with the fields
  `userDeviceId`, `userProfileNumber`, `applicationNumber`, `lastUsedDeviceApplicationKey`,
  `lastUsedDeviceName`, `lastUsedDeviceUploadTime`, `imageUrl`, `released`; the upload time is read
  as epoch milliseconds.
- The application still parses defensively: a `null` value means "unknown", a missing field or another type fails the read with
  `BAD_RESPONSE`. The names of the fields received are logged once after a start (never the
  values), and the error of a missing field names them too.
- A second 401 on this call does **not** mark the token chain `LOGIN_REQUIRED`: an optional read must
  not stop the challenge reads.

### Request budget

One synchronisation: the watch check, `non-completed`, `virtualChallenge/inProgress`, the owner's
profile and `challenge/active`, plus a token refresh about once a day. In addition `badgeChallenge/available`, **at most
once every 6 hours** (`sweat-deadline.sync.available-interval`; counted from the start of the latest run that attempted it, a failed attempt included,
so about 3-4 requests a day, the 06:40 synchronisation before the morning e-mail among them) and never after a refusal
(403, 429, login) that skipped the other lists. The log says `Garmin lists N badge challenges not joined` (a count only). While an ended week waits for its final
result and `challenge/active` no longer lists it, each synchronisation adds one `challenge/previous`: normally
from Monday midnight until about 13:00 (about a dozen requests a week), and for at most 3 days if no result
comes. Only when a challenge
vanished from a joined list (it ended or was left, a few times a month): the pages of `completed`
and one `badgeChallenge/{uuid}` per vanished badge challenge not found there.

With the [automatic refresh](../domain/challenges.md#automatic-refresh): between 06:00 and 24:00 one
watch check every 5 minutes (12 an hour), and a full synchronisation at least once an hour plus one
after every new upload of the watch. An e-mail that waits for the watch checks every 5 minutes for
at most 30 minutes. Every request is logged by name (`Request: ...`), so the rate can be counted.
The spike used about 25 requests in total.

## Rules for the integration

- Garmin can change or block these endpoints at any time; the integration must fail loudly
  (log, UI banner, e-mail note) instead of silently reporting zero progress.
- Requests are kept to a minimum: the only polling is one light request every 5 minutes in the
  daytime, a full synchronisation runs only when it can bring something new (and hourly), and after a
  403 or 429 the automatic requests pause for growing periods (owner's decision, December 2026).
- The password never leaves the owner's computer except to Garmin. Only tokens reach the
  application, which stores them encrypted and refreshes them itself.
- Never log tokens, the token endpoint's response body, or the challenge payloads at INFO level.

## Recommendation for the Java integration

Implement the integration in Java with Spring `WebClient`; no Python at run time.

1. **Login stays outside the application.** The owner runs `tools/garmin-login` (MFA) when there
   are no valid tokens; the application never sees the password.
2. **Hand-over once.** The token file is passed to the application once through the secret
   `GARMIN_BOOTSTRAP_TOKENS`, used only when the database holds no tokens yet. From then on the
   application owns the token chain; the owner deletes the local file or uses `--force` next time
   (a new login starts a new, independent chain).
3. **Storage.** Tokens live in one database row, encrypted with AES-GCM using the key from the
   secret `GARMIN_TOKEN_ENCRYPTION_KEY`, with the access token's `exp` and the refresh token's
   expiry (now + `refresh_token_expires_in`) stored in clear for scheduling and alerts.
4. **Refresh.** Before each synchronisation, when the access token expires within 15 minutes, and
   once after a 401: POST to the token endpoint, then persist the rotated pair **before** using
   it. Serialise refreshes (one in flight). A scheduled refresh at least daily keeps the 30-day
   window open even when synchronisation is paused.
5. **Reads.** `GET` the endpoints above with `Authorization: Bearer` and the mobile-app headers;
   map `badgeUnitId`, keep raw ids and unknown values.
6. **Failure.** A refused refresh (400/401) or 403/429 on reads marks the integration broken:
   log, UI banner, note in the morning e-mail asking the owner to run the login tool again. No
   retry loops against Garmin.

## Implementation (roadmap step 3)

Package `garmin`: `GarminChallengeClient` (reads), `GarminAuthClient` (token endpoint),
`GarminTokenService` (token chain), `GarminTokenStore` (table `garmin_token`), `TokenCipher`
(AES-GCM). Configuration under `sweat-deadline.garmin` in `application.yml`; secrets in
[../deployment/credentials.md](../deployment/credentials.md).

### Token storage and refresh (implemented)

- **Bootstrap.** While the table holds no tokens, `GARMIN_BOOTSTRAP_TOKENS` (the file of
  tools/garmin-login) is imported on first use. A SHA-256 fingerprint of its refresh token is
  stored, so the same file is never imported twice. When the stored chain needs a new login and
  the variable holds a **different** file (the owner logged in again and updated the Secret), the
  new file replaces the chain; the old file does not revive a refused chain. Both writes are
  conditional on the row they were decided on (an insert only while there is no row, a
  replacement only while the payload is still the one read), so a caller that read the table
  earlier can never overwrite a chain that another caller imported or refreshed meanwhile.
- **Storage.** One row: `payload` = 12-byte nonce + AES-256-GCM ciphertext (128-bit tag, fixed
  associated data) of the token JSON; key `GARMIN_TOKEN_ENCRYPTION_KEY` (base64 of 32 bytes).
  In clear: `access_expires_at` (the JWT's `exp`), `refresh_expires_at` (now +
  `refresh_token_expires_in`, unknown until the first refresh), `refreshed_at`, `origin`,
  `login_required` and its reason.
- **When to refresh.** Before a read, when the access token expires within `refresh-margin`
  (15 min), when it was never refreshed (so the first synchronisation after the bootstrap takes the
  chain over at once), or when the last refresh is older than `refresh-max-age` (20 h). With the
  two daily synchronisations and the 03:15 keep-alive this means about one refresh a day.
- **Rotation.** The rotated pair is saved (with up to three database retries) **before** the new
  access token is used. A refresh that started always completes and saves, even if its caller is
  cancelled. Only one refresh runs at a time; concurrent callers share it, and a caller that
  arrives after it finished uses the stored token instead of refreshing again.
- **401 on a read:** one refresh, one repeat of the request. A second 401 marks the chain
  `LOGIN_REQUIRED`.
- **Refused refresh (400/401):** the chain is marked `LOGIN_REQUIRED`; nothing retries it.
- **Tokens that do not decrypt** (wrong `GARMIN_TOKEN_ENCRYPTION_KEY`): reported as
  `LOGIN_REQUIRED` with a reason naming the key, but **not** stored as such, so restoring the right
  key recovers the chain; a different bootstrap file (a new login) replaces it.
- **403, 429:** the synchronisation stops (no further request in that run, the virtual list is
  skipped), the chain is **not** marked; the automatic refresh pauses
  ([challenges.md](../domain/challenges.md#automatic-refresh)), the next scheduled run tries again.
  No retry loops.
- **Network errors, 5xx, timeouts (30 s), unreadable bodies:** that list fails; the run goes on
  with the other list.
- **Never logged:** tokens, the token endpoint's response, challenge payloads. Exceptions carry
  the call name and HTTP status only; `toString()` of every token-holding type is redacted.
  Verified by a test that captures the log output of a full refresh.

### Headers

`Authorization: Bearer`, `Accept: application/json`, `User-Agent: GCM-Android-5.23`
(`sweat-deadline.garmin.user-agent`) and `X-Garmin-Client-Platform: Android`. The library's
`X-Garmin-User-Agent` value was not recorded in the spike, so it is not sent rather than guessed;
reads were verified to work with `Authorization` and `Accept` alone.

### Status

The application starts and serves the UI and the API without an encryption key or tokens;
`GET /api/sync` reports `NOT_CONFIGURED`, `NO_TOKENS` or `LOGIN_REQUIRED` with a reason and
`loginNeeded: true`, and every synchronisation is recorded as failed with that code.

**Verified against the real account** (17 December 2026, version 0.1.0 in the cluster): the
Java client end to end. The tokens of `tools/garmin-login` were imported from
`GARMIN_BOOTSTRAP_TOKENS`, refreshed at once, and the first synchronisation read the joined badge
and virtual challenges (18 challenges, 17 snapshots). All 18 matched the owner's Garmin Connect
page, progress included (differences only from rounding). A first start-up synchronisation right
after a restart is skipped by the 10-minute guard when the previous run is younger than that.

**Not verified:** the paging of `completed`, the single-challenge endpoint for ended challenges,
and how ended virtual challenges are reported (nothing has ended since the deployment).

**Found by the comparison, fixed in 0.2.0:** Garmin Connect showed 31 challenges and version 0.1.0 got 18. Twelve joined challenges were missing (for example "December Battery Recharge", "Calories burned", "Meditation", "Intense Cardio", "Brisk Walk", "Downhill", "HRV Balance", "Intense December"): they are exclusive challenges, served only with `includeExclusive=true`, which the client now sends. The weekly step challenge ("40K steps") is now read and stored as `AD_HOC`. Version 0.2.0 runs in the cluster since 18 December 2026: the synchronisation (badge, virtual and ad-hoc parts all OK) stores 31 challenges, the same number Garmin Connect shows. Only the count was compared; names and progress of the 13 newly read challenges were not compared one by one.

## Open questions

Decided by the owner: no Personal API key for the MVP; revisit when a use for it appears.
Ad-hoc challenges of `adhocchallenge-service` (created by hand by the owner or friends, ranking only) are
ignored; only the weekly step challenge is read, and hidden once Steps Podium is earned.

Settled in roadmap step 3 (defaults, the owner may change them):

- **Status and category ids.** Garmin labels each challenge with numbers it does not explain: a
  status (`badgeChallengeStatusId`) and a sport category (`challengeCategoryId`). The meanings in
  the tables above were deduced from the owner's own challenges. The application does not use the
  status id (it derives "upcoming / running / ended" from the dates) and stores the category only
  for display (icon, grouping), so a wrong guess costs a wrong icon, not wrong progress.
- **Rare units.** Garmin's unit dictionary also has `mi` and `challenges`, but none of the owner's challenges used
  them, so the exact scale of their values is unknown. Such a challenge is stored with unit `UNKNOWN` and its raw id, shown with its raw
  numbers, and logged once as a warning.
