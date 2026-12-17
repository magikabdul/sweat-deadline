package cloud.cholewa.sweatdeadline.garmin.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * Answer of {@code /challenge-service/challenge/active}: the ad-hoc (friends) step challenges of the owner, as the
 * Garmin Connect page reads them (docs/garmin/integration.md, "Weekly step challenge").
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GarminAdHocChallenges(List<Challenge> challengeDTOs) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Challenge(Long challengeId, Level challengeLevelDTO, String startTimeInTimezone,
                            String endTimeInTimezone, List<Player> players) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Level(String key, Integer expectedStepCount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Player(Long userProfileId, Integer totalSteps) {
    }
}
