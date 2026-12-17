package cloud.cholewa.sweatdeadline.challenge;

import java.util.Arrays;

/**
 * Garmin's {@code badgeUnitId}, values in Garmin's base unit (docs/garmin/integration.md, "Units").
 */
public enum ChallengeUnit {
    NONE(0),
    DISTANCE_M(1),
    ELEVATION_M(2),
    ACTIVITIES(3),
    DAYS(4),
    STEPS(5),
    SECONDS(7),
    LIKES(11),
    SWIM_M(12),
    /** Not seen in the owner's data (6 mi, 8 challenges, 9 kilocalories, 10 weeks, or new ones): raw numbers. */
    UNKNOWN(-1);

    private final int garminId;

    ChallengeUnit(int garminId) {
        this.garminId = garminId;
    }

    public static ChallengeUnit fromGarminId(Integer id) {
        if (id == null) {
            return UNKNOWN;
        }
        return Arrays.stream(values()).filter(unit -> unit.garminId == id).findFirst().orElse(UNKNOWN);
    }
}
