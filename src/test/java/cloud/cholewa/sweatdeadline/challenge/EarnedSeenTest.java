package cloud.cholewa.sweatdeadline.challenge;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** When the application first learns that something was earned (docs/reports/morning-email.md). */
class EarnedSeenTest {

    private static final Instant NOW = Instant.parse("2026-12-30T22:40:00Z");
    private static final Instant BEFORE = Instant.parse("2026-12-29T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);
    private static final LocalDateTime EARNED = LocalDateTime.of(2026, 12, 30, 22, 30);

    @Test
    void aChallengeTurningEarnedIsSeenNowNoMatterWhenGarminSaysTheGoalWasReached() {
        Challenge existing = Challenge.builder().build();

        assertThat(EarnedSeen.ofChallenge(existing, EARNED, false, NOW)).isEqualTo(NOW);
    }

    @Test
    void theMomentIsKeptOnceSet() {
        Challenge existing = Challenge.builder().earnedAt(EARNED).earnedSeenAt(BEFORE).build();

        assertThat(EarnedSeen.ofChallenge(existing, EARNED, false, NOW)).isEqualTo(BEFORE);
    }

    @Test
    void aChallengeEarnedBeforeTheMomentWasRecordedIsNotNews() {
        Challenge existing = Challenge.builder().earnedAt(EARNED.minusDays(5)).build();

        assertThat(EarnedSeen.ofChallenge(existing, EARNED.minusDays(5), false, NOW)).isNull();
    }

    @Test
    void aChallengeFoundAlreadyEarnedByTheFirstImportIsNotNewsButALaterOneIs() {
        assertThat(EarnedSeen.ofChallenge(null, EARNED, true, NOW)).isNull();
        assertThat(EarnedSeen.ofChallenge(null, EARNED, false, NOW)).isEqualTo(NOW);
    }

    @Test
    void aChallengeNotEarnedHasNoMoment() {
        assertThat(EarnedSeen.ofChallenge(Challenge.builder().build(), null, false, NOW)).isNull();
    }

    @Test
    void aBadgeReadADayLateStillGetsItsMomentFromTheRead() {
        Badge existing = Badge.builder().earnedNumber(0).build();
        Badge read = Badge.builder().earnedNumber(1).earnedDate(TODAY.minusDays(1)).build();

        assertThat(EarnedSeen.ofBadge(existing, read, NOW, TODAY)).isEqualTo(NOW);
    }

    @Test
    void aBadgeEarnedAgainGetsANewMomentAndOneNotEarnedAgainKeepsIt() {
        Badge existing = Badge.builder().earnedNumber(1).earnedDate(TODAY.minusDays(9)).earnedSeenAt(BEFORE).build();
        Badge again = Badge.builder().earnedNumber(2).earnedDate(TODAY).build();
        Badge same = Badge.builder().earnedNumber(1).earnedDate(TODAY.minusDays(9)).build();

        assertThat(EarnedSeen.ofBadge(existing, again, NOW, TODAY)).isEqualTo(NOW);
        assertThat(EarnedSeen.ofBadge(existing, same, NOW, TODAY)).isEqualTo(BEFORE);
    }

    @Test
    void aBadgeFirstListedLongAfterItWasEarnedIsNotNews() {
        Badge old = Badge.builder().earnedNumber(3).earnedDate(TODAY.minusDays(30)).build();
        Badge recent = Badge.builder().earnedNumber(1).earnedDate(TODAY.minusDays(1)).build();

        assertThat(EarnedSeen.ofBadge(null, old, NOW, TODAY)).isNull();
        assertThat(EarnedSeen.ofBadge(null, recent, NOW, TODAY)).isEqualTo(NOW);
    }

    @Test
    void aBadgeNotEarnedHasNoMoment() {
        assertThat(EarnedSeen.ofBadge(null, Badge.builder().build(), NOW, TODAY)).isNull();
        assertThat(EarnedSeen.ofBadge(Badge.builder().earnedSeenAt(BEFORE).build(), Badge.builder().build(), NOW, TODAY))
            .isEqualTo(BEFORE);
    }
}
