package cloud.cholewa.sweatdeadline.garmin.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;

/**
 * One badge as {@code badge-service} returns it, in the lists and in {@code detail/v3}
 * (docs/garmin/integration.md, "Badges that are not challenges"). Personal fields are not read.
 *
 * @param badgeTypeIds 1 one-time, 3 repeatable, 4 cumulative, and the rest of Garmin's dictionary
 * @param badgeEarnedNumber how many times it was earned; a repeatable badge can be earned again
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GarminBadge(
    Long badgeId,
    String badgeKey,
    String badgeName,
    Integer badgeCategoryId,
    List<Integer> badgeTypeIds,
    Integer badgeUnitId,
    BigDecimal badgeTargetValue,
    BigDecimal badgeProgressValue,
    String badgeEarnedDate,
    Integer badgeEarnedNumber
) {
}
