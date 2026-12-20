package cloud.cholewa.sweatdeadline.garmin;

import cloud.cholewa.sweatdeadline.garmin.model.GarminAdHocChallenges;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import cloud.cholewa.sweatdeadline.garmin.model.GarminStanding;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Turns the owner's entry of an ad-hoc step challenge into the shape of a badge challenge, so that it goes through
 * the same synchronisation: goal = the level's step count, progress = the owner's total steps, plus the owner's place
 * in the ranking. A challenge without a step goal, or one the owner does not play in, is left out.
 */
final class GarminAdHoc {

    private static final int STEPS_UNIT = 5;
    private static final int STEPS_CATEGORY = 4;
    private static final int CUMULATIVE_TYPE = 4;
    private static final String LAST_SECOND = "T23:59:59.0";
    private static final String PLAYER_ID = "userProfileId";
    private static final String PLAYER_STEPS = "totalSteps";
    private static final String PLAYER_RANK = "currentRanking";

    private GarminAdHoc() {
    }

    static List<GarminChallenge> of(GarminAdHocChallenges active, long ownerId) {
        if (active.challengeDTOs() == null) {
            // only an explicit [] is "no challenge": a missing list must not make stored challenges look gone
            throw new GarminException(GarminFailure.BAD_RESPONSE, "Garmin ad-hoc challenges answered without a challenge list");
        }
        return active.challengeDTOs().stream()
            .filter(Objects::nonNull)
            .map(dto -> own(dto, ownerId))
            .flatMap(Optional::stream)
            .toList();
    }

    /** Whether the entry holds what an ended week needs: its days and the owner's place as a complete one. */
    static boolean completeResult(GarminChallenge challenge) {
        return challenge.startDate() != null && challenge.endDate() != null && challenge.standing().complete();
    }

    /** The names (never the values) of the players' fields, to verify them against a real answer. */
    static String playerFields(GarminAdHocChallenges active) {
        return Stream.ofNullable(active.challengeDTOs())
            .flatMap(List::stream)
            .filter(Objects::nonNull)
            .flatMap(GarminAdHoc::playerStream)
            .flatMap(GarminAdHoc::fieldNames)
            .distinct()
            .sorted()
            .collect(Collectors.joining(", "));
    }

    private static Stream<Map<String, Object>> playerStream(GarminAdHocChallenges.Challenge dto) {
        return players(dto).stream();
    }

    private static Stream<String> fieldNames(Map<String, Object> player) {
        return player.keySet().stream();
    }

    private static List<Map<String, Object>> players(GarminAdHocChallenges.Challenge dto) {
        return dto.players() == null ? List.of() : dto.players().stream().filter(Objects::nonNull).toList();
    }

    private static Optional<GarminChallenge> own(GarminAdHocChallenges.Challenge dto, long ownerId) {
        if (dto.challengeId() == null || dto.challengeLevelDTO() == null || dto.challengeLevelDTO().expectedStepCount() == null) {
            return Optional.empty();
        }
        List<Map<String, Object>> players = players(dto);
        return players.stream()
            .filter(player -> isPlayer(player, ownerId))
            .findFirst()
            .map(owner -> challenge(dto, owner, players));
    }

    private static boolean isPlayer(Map<String, Object> player, long id) {
        return player.get(PLAYER_ID) instanceof Number number && number.longValue() == id;
    }

    private static long steps(Map<String, Object> player) {
        return player.get(PLAYER_STEPS) instanceof Number number ? number.longValue() : 0;
    }

    /** Garmin's ranking when it sends one, otherwise the place the totals give. */
    private static GarminStanding standing(Map<String, Object> owner, List<Map<String, Object>> players) {
        List<Long> others = players.stream()
            .filter(player -> player != owner)
            .map(GarminAdHoc::steps)
            .sorted(Comparator.reverseOrder())
            .toList();
        BigDecimal rival = others.size() < GarminStanding.PODIUM_PLACES
            ? null
            : BigDecimal.valueOf(others.get(GarminStanding.PODIUM_PLACES - 1));
        return new GarminStanding(rank(owner, others), rival, complete(owner, players));
    }

    private static boolean complete(Map<String, Object> owner, List<Map<String, Object>> players) {
        return counted(owner) && (hasRank(owner) || players.stream().allMatch(GarminAdHoc::counted));
    }

    private static boolean counted(Map<String, Object> player) {
        return player.get(PLAYER_STEPS) instanceof Number;
    }

    private static boolean hasRank(Map<String, Object> player) {
        return player.get(PLAYER_RANK) instanceof Number number && number.intValue() > 0;
    }

    private static int rank(Map<String, Object> owner, List<Long> others) {
        if (owner.get(PLAYER_RANK) instanceof Number number && number.intValue() > 0) {
            return number.intValue();
        }
        long ahead = others.stream().filter(total -> total > steps(owner)).count();
        return Math.toIntExact(ahead) + 1;
    }

    private static GarminChallenge challenge(GarminAdHocChallenges.Challenge dto, Map<String, Object> owner,
                                             List<Map<String, Object>> players) {
        String key = dto.challengeLevelDTO().key() != null ? dto.challengeLevelDTO().key() : "steps";
        return new GarminChallenge(
            String.valueOf(dto.challengeId()),
            "Weekly " + key + " steps",
            "adhoc_steps_" + key.toLowerCase(Locale.ROOT),
            STEPS_CATEGORY,
            null,
            dto.startTimeInTimezone(),
            lastDay(dto.endTimeInTimezone()),
            STEPS_UNIT,
            BigDecimal.valueOf(dto.challengeLevelDTO().expectedStepCount()),
            BigDecimal.valueOf(steps(owner)),
            null,
            List.of(CUMULATIVE_TYPE),
            true,
            standing(owner, players));
    }

    /**
     * Garmin's end is the instant after the last day ({@code 2026-12-21T00:00:00.0} for a week that ends on the
     * 20th); a badge challenge's end is the last second of its last day.
     */
    static String lastDay(String end) {
        if (end == null) {
            return null;
        }
        try {
            LocalDateTime parsed = LocalDateTime.parse(end.replace(' ', 'T'));
            LocalDateTime lastDay = parsed.toLocalTime().equals(LocalTime.MIDNIGHT) ? parsed.minusDays(1) : parsed;
            return lastDay.toLocalDate() + LAST_SECOND;
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
