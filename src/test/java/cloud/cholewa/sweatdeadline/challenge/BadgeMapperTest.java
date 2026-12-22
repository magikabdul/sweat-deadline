package cloud.cholewa.sweatdeadline.challenge;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.garmin.model.GarminBadge;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BadgeMapperTest {

    private static GarminBadge badge(String key, List<Integer> types, String target, String progress) {
        return new GarminBadge(1L, key, "Name", 7, types, 4, target == null ? null : new BigDecimal(target),
            progress == null ? null : new BigDecimal(progress), "2026-12-01T06:00:00.0", 2);
    }

    @Test
    void anUnearnedBadgeNeedsATargetAndAProgress() {
        assertThat(BadgeMapper.worthFollowing(badge("steps_30", List.of(4), "30.0", "12.0"), false)).isTrue();
        assertThat(BadgeMapper.worthFollowing(badge("steps_30", List.of(4), "30.0", null), false)).isFalse();
        assertThat(BadgeMapper.worthFollowing(badge("sleep_8hr", List.of(1), null, "0.0"), false)).isFalse();
        assertThat(BadgeMapper.worthFollowing(badge("steps_30", List.of(4), "0.0", "0.0"), false)).isFalse();
    }

    @Test
    void anEarnedBadgeIsOnlyWorthFollowingWhenItIsRepeatable() {
        assertThat(BadgeMapper.worthFollowing(badge("sleep_30", List.of(3, 4), "30.0", "30.0"), true)).isTrue();
        assertThat(BadgeMapper.worthFollowing(badge("sleep_100", List.of(1), "1.0", "1.0"), true)).isFalse();
        assertThat(BadgeMapper.worthFollowing(badge("sleep_30", null, "30.0", "30.0"), true)).isFalse();
    }

    @Test
    void aBadgeWithNeitherANameNorAKeyIsLeftOut() {
        GarminBadge nameless = new GarminBadge(5L, null, " ", 7, List.of(4), 4, BigDecimal.TEN, BigDecimal.ONE, null, null);
        GarminBadge keyOnly = new GarminBadge(6L, "sleep_30", null, 7, List.of(4), 4, BigDecimal.TEN, BigDecimal.ONE, null, null);

        assertThat(BadgeMapper.worthFollowing(nameless, false)).isFalse();
        assertThat(BadgeMapper.worthFollowing(keyOnly, false)).isTrue();
    }

    @Test
    void badgesThatDuplicateChallengesOrHaveNoIdAreLeftOut() {
        assertThat(BadgeMapper.worthFollowing(badge("challenge_total_step_300k", List.of(4), "300000.0", "5.0"), false))
            .isFalse();
        assertThat(BadgeMapper.worthFollowing(badge("virtual_hike", List.of(4), "100.0", "5.0"), false)).isFalse();
        GarminBadge noId = new GarminBadge(null, "k", "n", 1, List.of(4), 4, BigDecimal.TEN, BigDecimal.ONE, null, null);
        assertThat(BadgeMapper.worthFollowing(noId, false)).isFalse();
    }

    @Test
    void describesTheBadgeWithoutAProgressAsUnknown() {
        Instant now = Instant.parse("2026-12-22T05:00:00Z");

        Badge unknown = BadgeMapper.describe(Badge.builder(), badge("sleep_30", List.of(3), "30.0", "30.0"), null, now).build();
        Badge known = BadgeMapper.describe(Badge.builder(), badge("sleep_30", List.of(3), "30.0", "30.0"),
            BigDecimal.valueOf(9), now).build();

        assertThat(unknown.getProgress()).isNull();
        assertThat(unknown.getProgressReadAt()).isNull();
        assertThat(unknown.isRepeatable()).isTrue();
        assertThat(unknown.getEarnedNumber()).isEqualTo(2);
        assertThat(unknown.getEarnedDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(unknown.getUnit()).isEqualTo(ChallengeUnit.DAYS);
        assertThat(known.getProgress()).isEqualByComparingTo("9");
        assertThat(known.getProgressReadAt()).isEqualTo(now);
    }
}
