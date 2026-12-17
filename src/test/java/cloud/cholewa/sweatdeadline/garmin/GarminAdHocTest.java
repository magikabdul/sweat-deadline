package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cloud.cholewa.sweatdeadline.garmin.model.GarminAdHocChallenges;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.util.List;
import org.junit.jupiter.api.Test;

class GarminAdHocTest {

    private static final long OWNER = 42L;

    @Test
    void takesTheOwnersTotalAndTheLevelsGoal() {
        List<GarminChallenge> result = GarminAdHoc.of(active(dto(1L, level("40K", 40000), players(7L, 100, OWNER, 26632))), OWNER);

        assertThat(result).singleElement().satisfies(c -> {
            assertThat(c.uuid()).isEqualTo("1");
            assertThat(c.badgeChallengeName()).isEqualTo("Weekly 40K steps");
            assertThat(c.badgeTargetValue()).isEqualByComparingTo("40000");
            assertThat(c.badgeProgressValue()).isEqualByComparingTo("26632");
            assertThat(c.badgeUnitId()).isEqualTo(5);
            assertThat(c.badgeTypeIds()).containsExactly(4);
            assertThat(c.userJoined()).isTrue();
        });
    }

    @Test
    void theEndOfAWeekIsItsLastDay() {
        assertThat(GarminAdHoc.lastDay("2026-12-21T00:00:00.0")).isEqualTo("2026-12-20T23:59:59.0");
        assertThat(GarminAdHoc.lastDay("2026-12-21T12:00:00.0")).isEqualTo("2026-12-21T23:59:59.0");
        assertThat(GarminAdHoc.lastDay("garbage")).isNull();
        assertThat(GarminAdHoc.lastDay(null)).isNull();
    }

    @Test
    void leavesOutChallengesWithoutTheOwnerOrAStepGoal() {
        GarminAdHocChallenges active = active(
            dto(1L, level("40K", 40000), players(7L, 100, 8L, 5)),
            dto(2L, level("40K", null), players(OWNER, 1, 8L, 5)),
            dto(3L, null, players(OWNER, 1, 8L, 5)),
            dto(null, level("40K", 40000), players(OWNER, 1, 8L, 5)));

        assertThat(GarminAdHoc.of(active, OWNER)).isEmpty();
        assertThat(GarminAdHoc.of(new GarminAdHocChallenges(List.of()), OWNER)).isEmpty();
    }

    @Test
    void aMissingListIsABadResponseNotAnEmptyOne() {
        assertThatThrownBy(() -> GarminAdHoc.of(new GarminAdHocChallenges(null), OWNER))
            .isInstanceOfSatisfying(GarminException.class, e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.BAD_RESPONSE));
    }

    private static GarminAdHocChallenges active(GarminAdHocChallenges.Challenge... items) {
        return new GarminAdHocChallenges(List.of(items));
    }

    private static GarminAdHocChallenges.Challenge dto(Long id, GarminAdHocChallenges.Level level,
                                                       List<GarminAdHocChallenges.Player> players) {
        return new GarminAdHocChallenges.Challenge(id, level, "2026-12-14T00:00:00.0", "2026-12-21T00:00:00.0", players);
    }

    private static GarminAdHocChallenges.Level level(String key, Integer steps) {
        return new GarminAdHocChallenges.Level(key, steps);
    }

    private static List<GarminAdHocChallenges.Player> players(long first, int firstSteps, long second, int secondSteps) {
        return List.of(new GarminAdHocChallenges.Player(first, firstSteps), new GarminAdHocChallenges.Player(second, secondSteps));
    }
}
