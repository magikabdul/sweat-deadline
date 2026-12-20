package cloud.cholewa.sweatdeadline.garmin.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;

/**
 * One badge or virtual challenge as Garmin returns it (docs/garmin/integration.md, "Badge challenge fields").
 * Dates stay text here: Garmin writes local date-times such as {@code 2026-12-01T00:00:00.0}, parsed leniently by
 * the challenge mapper.
 *
 * @param standing the owner's place in a ranking; only an ad-hoc challenge has one
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GarminChallenge(
    String uuid,
    String badgeChallengeName,
    String badgeKey,
    Integer challengeCategoryId,
    Integer badgeChallengeStatusId,
    String startDate,
    String endDate,
    Integer badgeUnitId,
    BigDecimal badgeTargetValue,
    BigDecimal badgeProgressValue,
    String badgeEarnedDate,
    List<Integer> badgeTypeIds,
    Boolean userJoined,
    GarminStanding standing
) {
}
