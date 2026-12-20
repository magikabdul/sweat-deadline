package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import cloud.cholewa.sweatdeadline.garmin.model.GarminStanding;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;

/**
 * Garmin's challenge fields to the stored model. Raw ids are kept; unknown values never fail the synchronisation.
 */
@Slf4j
final class ChallengeMapper {

    private static final int CUMULATIVE_TYPE = 4;

    private ChallengeMapper() {
    }

    /**
     * Copies Garmin's description of the challenge onto {@code target}; progress goes to snapshots, not here.
     */
    static Challenge.ChallengeBuilder describe(Challenge.ChallengeBuilder target, GarminChallenge source) {
        ChallengeUnit unit = ChallengeUnit.fromGarminId(source.badgeUnitId());
        ChallengeKind kind = kind(source.badgeTypeIds(), unit);
        return target
            .name(source.badgeChallengeName() != null ? source.badgeChallengeName() : source.uuid())
            .badgeKey(source.badgeKey())
            .kind(kind)
            .categoryId(source.challengeCategoryId())
            .unit(unit)
            .unitId(source.badgeUnitId())
            .goal(goal(kind, source.badgeTargetValue()))
            .startDate(date(source.startDate()))
            .endDate(date(source.endDate()))
            .ranking(ranking(source.standing()))
            .rivalProgress(rivalProgress(source.standing()));
    }

    private static Integer ranking(GarminStanding standing) {
        return standing == null ? null : standing.rank();
    }

    private static BigDecimal rivalProgress(GarminStanding standing) {
        return standing == null ? null : standing.rivalSteps();
    }

    static ChallengeKind kind(List<Integer> typeIds, ChallengeUnit unit) {
        if (unit == ChallengeUnit.NONE) {
            return ChallengeKind.ONE_TIME;
        }
        if (typeIds == null || typeIds.isEmpty() || typeIds.contains(CUMULATIVE_TYPE)) {
            return ChallengeKind.CUMULATIVE;
        }
        return ChallengeKind.ONE_TIME;
    }

    static BigDecimal goal(ChallengeKind kind, BigDecimal target) {
        if (kind != ChallengeKind.CUMULATIVE || target == null || target.signum() <= 0) {
            return null;
        }
        return target;
    }

    /**
     * The date part of Garmin's local date-time ({@code 2026-12-31T23:59:59.0}), or {@code null}.
     */
    static LocalDate date(String value) {
        if (value == null || value.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(value.substring(0, 10));
        } catch (DateTimeParseException e) {
            log.warn("Unreadable Garmin date '{}' ignored", value);
            return null;
        }
    }

    /**
     * Garmin's local date-time ({@code 2026-12-14T18:22:05.0}), or {@code null}.
     */
    static LocalDateTime dateTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (DateTimeParseException e) {
            LocalDate day = date(value);
            return day != null ? day.atStartOfDay() : null;
        }
    }
}
