package cloud.cholewa.sweatdeadline.garmin;

import cloud.cholewa.sweatdeadline.garmin.model.GarminAdHocChallenges;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Turns the owner's entry of an ad-hoc step challenge into the shape of a badge challenge, so that it goes through
 * the same synchronisation: goal = the level's step count, progress = the owner's total steps. A challenge without
 * a step goal, or one the owner does not play in, is left out.
 */
final class GarminAdHoc {

    private static final int STEPS_UNIT = 5;
    private static final int STEPS_CATEGORY = 4;
    private static final int CUMULATIVE_TYPE = 4;
    private static final String LAST_SECOND = "T23:59:59.0";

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

    private static Optional<GarminChallenge> own(GarminAdHocChallenges.Challenge dto, long ownerId) {
        if (dto.challengeId() == null || dto.challengeLevelDTO() == null || dto.challengeLevelDTO().expectedStepCount() == null
            || dto.players() == null) {
            return Optional.empty();
        }
        return dto.players().stream()
            .filter(player -> Objects.equals(player.userProfileId(), ownerId))
            .findFirst()
            .map(player -> challenge(dto, player));
    }

    private static GarminChallenge challenge(GarminAdHocChallenges.Challenge dto, GarminAdHocChallenges.Player player) {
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
            BigDecimal.valueOf(player.totalSteps() != null ? player.totalSteps() : 0),
            null,
            List.of(CUMULATIVE_TYPE),
            true);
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
