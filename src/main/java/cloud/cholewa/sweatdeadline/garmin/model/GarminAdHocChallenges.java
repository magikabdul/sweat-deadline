package cloud.cholewa.sweatdeadline.garmin.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Map;

/**
 * Answer of {@code /challenge-service/challenge/active}: the ad-hoc (friends) step challenges of the owner, as the
 * Garmin Connect page reads them (docs/garmin/integration.md, "Weekly step challenge").
 *
 * <p>Players stay untyped: their field names are not verified against a real account, so they are read one by one
 * and their names (never their values) are logged.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GarminAdHocChallenges(List<Challenge> challengeDTOs) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Challenge(Long challengeId, Level challengeLevelDTO, String startTimeInTimezone,
                            String endTimeInTimezone, List<Map<String, Object>> players) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Level(String key, Integer expectedStepCount) {
    }
}
