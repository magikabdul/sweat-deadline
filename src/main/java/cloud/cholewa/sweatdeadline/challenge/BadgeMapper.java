package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.model.GarminBadge;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Garmin's badge fields to the stored model, and which badges are worth following at all.
 */
final class BadgeMapper {

    private static final int REPEATABLE_TYPE = 3;
    /** The badge duplicates a challenge that the challenge lists already carry. */
    private static final List<String> CHALLENGE_KEY_PREFIXES = List.of("challenge_", "virtual_");

    private BadgeMapper() {
    }

    /**
     * A badge not earned yet is worth following with a target and a progress; an earned one only when it is
     * repeatable (a streak that starts again). One-time badges have no progress, and the challenges are read elsewhere.
     */
    static boolean worthFollowing(GarminBadge badge, boolean earned) {
        boolean measurable = badge.badgeId() != null && named(badge) && badge.badgeTargetValue() != null
            && badge.badgeTargetValue().signum() > 0 && !duplicatesChallenge(badge);
        return measurable && (earned ? repeatable(badge) : badge.badgeProgressValue() != null);
    }

    private static boolean named(GarminBadge badge) {
        return hasText(badge.badgeName()) || hasText(badge.badgeKey());
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    static boolean repeatable(GarminBadge badge) {
        return badge.badgeTypeIds() != null && badge.badgeTypeIds().contains(REPEATABLE_TYPE);
    }

    private static boolean duplicatesChallenge(GarminBadge badge) {
        return badge.badgeKey() != null && CHALLENGE_KEY_PREFIXES.stream().anyMatch(badge.badgeKey()::startsWith);
    }

    /**
     * Copies Garmin's description of the badge onto {@code target}; {@code progress} is what was read now, null when
     * the badge's progress is not known (an earned badge that is not followed).
     */
    static Badge.BadgeBuilder describe(Badge.BadgeBuilder target, GarminBadge source, BigDecimal progress, Instant now) {
        ChallengeUnit unit = ChallengeUnit.fromGarminId(source.badgeUnitId());
        return target
            .garminBadgeId(source.badgeId())
            .badgeKey(source.badgeKey())
            .name(source.badgeName() != null ? source.badgeName() : source.badgeKey())
            .categoryId(source.badgeCategoryId())
            .unit(unit)
            .unitId(source.badgeUnitId())
            .target(source.badgeTargetValue())
            .progress(progress)
            .progressReadAt(progress == null ? null : now)
            .repeatable(repeatable(source))
            .earnedNumber(source.badgeEarnedNumber() == null ? 0 : source.badgeEarnedNumber())
            .earnedDate(ChallengeMapper.date(source.badgeEarnedDate()))
            .listed(true)
            .lastSeenAt(now);
    }
}
