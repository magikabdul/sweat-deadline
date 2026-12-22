package cloud.cholewa.sweatdeadline.support;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

/**
 * Anonymised Garmin payloads in the shapes documented in docs/garmin/integration.md.
 */
public final class GarminSamples {

    public static final String NON_COMPLETED = "/badgechallenge-service/badgeChallenge/non-completed";
    public static final String AVAILABLE = "/badgechallenge-service/badgeChallenge/available";
    public static final String COMPLETED = "/badgechallenge-service/badgeChallenge/completed";
    public static final String BADGE = "/badgechallenge-service/badgeChallenge/";
    public static final String VIRTUAL = "/badgechallenge-service/virtualChallenge/inProgress";
    public static final String ACTIVE_AD_HOC = "/challenge-service/challenge/active";
    public static final String PROFILE = "/userprofile-service/socialProfile";
    public static final String PREVIOUS_AD_HOC = "/challenge-service/challenge/previous";
    public static final String TOKEN = "/di-oauth2-service/oauth/token";
    public static final String CLIENT_ID = "GARMIN_CONNECT_MOBILE_ANDROID_DI_2025Q2";
    public static final String STEPS_UUID = "00000000000000000000000000000001";
    public static final String RUN_UUID = "00000000000000000000000000000002";
    public static final String ONE_TIME_UUID = "00000000000000000000000000000003";
    public static final String VIRTUAL_UUID = "00000000000000000000000000000009";
    public static final String PODIUM_UUID = "00000000000000000000000000000004";
    public static final long OWNER_ID = 4242L;
    public static final String WEEKLY_ID = "69300467";

    private GarminSamples() {
    }

    /**
     * An unsigned JWT with only the claims the application reads.
     */
    public static String jwt(Instant exp, String marker) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String header = encoder.encodeToString("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = encoder.encodeToString(("{\"exp\":" + exp.getEpochSecond() + ",\"jti\":\"" + marker + "\"}")
            .getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".c2lnbmF0dXJl";
    }

    public static String tokenFile(String accessToken, String refreshToken) {
        return """
            {"di_token": "%s", "di_refresh_token": "%s", "di_client_id": "%s"}""".formatted(accessToken, refreshToken, CLIENT_ID);
    }

    public static String tokenResponse(String accessToken, String refreshToken) {
        return """
            {"access_token": "%s", "token_type": "bearer", "refresh_token": "%s", "scope": "CONNECT_READ",
             "jti": "x", "expires_in": 87529, "refresh_token_expires_in": 2591999}""".formatted(accessToken, refreshToken);
    }

    public static String steps(String progress, String earned) {
        return challenge(STEPS_UUID, "December Step Month", "challenge_total_step_300k_2026_12", 4, "2026-12-01T00:00:00.0",
            "2026-12-31T23:59:59.0", 5, "300000.0", progress, earned, "[4, 6]");
    }

    public static String run(String progress, String earned) {
        return challenge(RUN_UUID, "Run 50 Miles in December", "challenge_total_run_50miles_2026_12", 1, "2026-12-01T00:00:00.0",
            "2026-12-31T23:59:59.0", 1, "80467.2", progress, earned, "[4]");
    }

    public static String oneTime(String earned) {
        return challenge(ONE_TIME_UUID, "Weekend 15K", "challenge_run_15k_2026_12", 1, "2026-12-12T00:00:00.0",
            "2026-12-13T23:59:59.0", 0, "0.0", "0.0", earned, "[1]");
    }

    public static String podium(String earned) {
        return challenge(PODIUM_UUID, "Steps Podium", "challenge_steps_podium_2026_12", 14, "2026-12-01T00:00:00.0",
            "2026-12-31T23:59:59.0", 4, "5.0", earned == null ? "1.0" : "5.0", earned, "[4]");
    }

    public static String profile() {
        return "{\"id\": 1, \"profileId\": " + OWNER_ID + ", \"displayName\": \"owner\"}";
    }

    /** The weekly step challenge: a friend leads, the owner has {@code steps}. */
    public static String weekly(int steps) {
        return """
            {"reasonCode": 0, "reasonMessage": null, "challengeDTOs": [{"challengeId": %s,
             "challengeLevelDTO": {"key": "40K", "expectedStepCount": 40000},
             "startTimeInTimezone": "2026-12-07T00:00:00.0", "endTimeInTimezone": "2026-12-14T00:00:00.0",
             "players": [{"userProfileId": 777, "totalSteps": 30000, "currentRanking": 1},
                         {"userProfileId": %d, "totalSteps": %d, "currentRanking": 2}]}]}"""
            .formatted(WEEKLY_ID, OWNER_ID, steps);
    }

    /** The weekly step challenge with four others ahead or behind, the owner with {@code steps}. */
    public static String weeklyRace(int steps) {
        return """
            {"challengeDTOs": [{"challengeId": %s,
             "challengeLevelDTO": {"key": "40K", "expectedStepCount": 40000},
             "startTimeInTimezone": "2026-12-07T00:00:00.0", "endTimeInTimezone": "2026-12-14T00:00:00.0",
             "players": [{"userProfileId": 777, "totalSteps": 45000}, {"userProfileId": 778, "totalSteps": 31000},
                         {"userProfileId": 779, "totalSteps": 28000}, {"userProfileId": 780, "totalSteps": 100},
                         {"userProfileId": %d, "totalSteps": %d}]}]}"""
            .formatted(WEEKLY_ID, OWNER_ID, steps);
    }

    public static String virtual(String progress, String earned) {
        return challenge(VIRTUAL_UUID, "Virtual Climb", "virtual_challenge_climb", 13, null, null, 2, "8848.0", progress,
            earned, "[4]");
    }

    public static String challenge(String uuid, String name, String key, int category, String start, String end, int unit,
                                   String target, String progress, String earned, String types) {
        return """
            {"uuid": "%s", "badgeChallengeName": "%s", "badgeKey": "%s", "challengeCategoryId": %d,
             "badgeChallengeStatusId": 2, "startDate": %s, "endDate": %s, "badgeUnitId": %d,
             "badgeTargetValue": %s, "badgeProgressValue": %s, "badgeEarnedDate": %s, "badgeTypeIds": %s,
             "badgePoints": 2, "userJoined": true, "joinDateLocal": null, "joinable": true, "premium": false}"""
            .formatted(uuid, name, key, category, quote(start), quote(end), unit, target, progress, quote(earned), types);
    }

    /** A running challenge the owner has not joined: no progress, {@code userJoined: false}. */
    public static String available(String uuid, String name, String key, String start, String end, int unit,
                                   String target) {
        return """
            {"uuid": "%s", "badgeChallengeName": "%s", "badgeKey": "%s", "challengeCategoryId": 4,
             "badgeChallengeStatusId": 2, "startDate": %s, "endDate": %s, "badgeUnitId": %d,
             "badgeTargetValue": %s, "badgeProgressValue": null, "badgeEarnedDate": null, "badgeTypeIds": [4],
             "badgePoints": 2, "userJoined": false, "joinDateLocal": null, "joinable": true, "premium": true}"""
            .formatted(uuid, name, key, quote(start), quote(end), unit, target);
    }

    public static final String BADGES_AVAILABLE = "/badge-service/badge/available";
    public static final String BADGES_EARNED = "/badge-service/badge/earned";

    public static String badgeDetailPath(long badgeId) {
        return "/badge-service/badge/detail/v3/" + badgeId;
    }

    /**
     * A badge of {@code badge-service}; all numbers in the tests are illustrative. {@code target} and
     * {@code progress} are JSON numbers or {@code null}, {@code types} a JSON array (3 repeatable, 4 cumulative).
     */
    public static String badge(long id, String key, String name, String types, String target, String progress,
                               int earnedNumber) {
        return """
            {"badgeId": %d, "badgeKey": "%s", "badgeName": "%s", "badgeCategoryId": 7, "badgeTypeIds": %s,
             "badgeUnitId": 4, "badgeTargetValue": %s, "badgeProgressValue": %s, "badgeEarnedDate": %s,
             "badgeEarnedNumber": %d, "badgeLimitCount": 250, "premium": false, "earnedByMe": %b}"""
            .formatted(id, key, name, types, target, progress, earnedNumber > 0 ? "\"2026-12-01T06:00:00.0\"" : "null",
                earnedNumber, earnedNumber > 0);
    }

    public static String list(String... items) {
        return "[" + String.join(",", items) + "]";
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    public static final String LAST_USED = "/device-service/deviceservice/mylastused";

    /** The answer of the last used device, with the upload time as epoch milliseconds (not verified at Garmin). */
    public static String lastUsed(java.time.Instant uploadedAt) {
        return "{\"userDeviceId\": 1, \"lastUsedDeviceUploadTime\": "
            + (uploadedAt == null ? null : uploadedAt.toEpochMilli()) + "}";
    }
}
