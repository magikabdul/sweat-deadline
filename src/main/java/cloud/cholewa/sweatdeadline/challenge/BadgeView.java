package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A badge as the API and the e-mail show it (docs/api/rest.md).
 *
 * @param progress   the current value; null while not known (an earned badge is read only once it is followed)
 * @param percent    progress as a whole percentage of the target, at most 100; null without a progress
 * @param remaining  what is left to the target; null without a progress
 * @param repeatable it can be earned again; {@code earnedNumber} says how many times it was
 * @param trackedAt  when the owner followed it; null while it is not
 * @param hiddenAt   when the owner hid it; null while visible
 */
public record BadgeView(
    long id,
    String name,
    String badgeKey,
    Integer categoryId,
    ChallengeUnit unit,
    Integer unitId,
    BigDecimal target,
    BigDecimal progress,
    Integer percent,
    BigDecimal remaining,
    boolean repeatable,
    int earnedNumber,
    LocalDate earnedDate,
    Instant progressReadAt,
    Instant trackedAt,
    Instant hiddenAt
) {
}
