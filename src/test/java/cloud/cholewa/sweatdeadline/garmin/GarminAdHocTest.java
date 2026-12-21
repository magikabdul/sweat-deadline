package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cloud.cholewa.sweatdeadline.garmin.model.GarminAdHocChallenges;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import cloud.cholewa.sweatdeadline.garmin.model.GarminStanding;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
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
    void belowThePodiumTheRivalIsTheThirdPlace() {
        assertThat(standing(player(7L, 500), player(8L, 400), player(9L, 300), player(OWNER, 200), player(10L, 100)))
            .isEqualTo(new GarminStanding(4, BigDecimal.valueOf(300), true));
    }

    @Test
    void onThePodiumTheRivalIsTheBestTotalBelowIt() {
        assertThat(standing(player(7L, 500), player(OWNER, 400), player(8L, 300), player(9L, 200), player(10L, 100)))
            .isEqualTo(new GarminStanding(2, BigDecimal.valueOf(200), true));
    }

    @Test
    void garminsOwnRankingWinsOverTheTotals() {
        assertThat(standing(player(7L, 500), ranked(OWNER, 400, 3), player(8L, 300)))
            .isEqualTo(new GarminStanding(3, null, true));
    }

    @Test
    void unreadablePlayerFieldsCountAsNothing() {
        assertThat(standing(Map.of("userProfileId", 7L, "totalSteps", "many"), ranked(OWNER, 400, 0)))
            .isEqualTo(new GarminStanding(1, null, false));
    }

    @Test
    void namesThePlayersFieldsWithoutTheirValues() {
        GarminAdHocChallenges active = active(dto(1L, level("40K", 40000), List.of(player(7L, 5), ranked(OWNER, 1, 2))));

        assertThat(GarminAdHoc.playerFields(active)).isEqualTo("currentRanking, totalSteps, userProfileId");
        assertThat(GarminAdHoc.playerFields(new GarminAdHocChallenges(null))).isEmpty();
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

    @SafeVarargs
    private static GarminStanding standing(Map<String, Object>... players) {
        return GarminAdHoc.of(active(dto(1L, level("40K", 40000), List.of(players))), OWNER).getFirst().standing();
    }

    private static GarminAdHocChallenges active(GarminAdHocChallenges.Challenge... items) {
        return new GarminAdHocChallenges(List.of(items));
    }

    private static GarminAdHocChallenges.Challenge dto(Long id, GarminAdHocChallenges.Level level,
                                                       List<Map<String, Object>> players) {
        return new GarminAdHocChallenges.Challenge(id, level, "2026-12-14T00:00:00.0", "2026-12-21T00:00:00.0", players);
    }

    private static GarminAdHocChallenges.Level level(String key, Integer steps) {
        return new GarminAdHocChallenges.Level(key, steps);
    }

    private static List<Map<String, Object>> players(long first, int firstSteps, long second, int secondSteps) {
        return List.of(player(first, firstSteps), player(second, secondSteps));
    }

    /** As Jackson reads a player: integers of either width. */
    private static Map<String, Object> player(long id, int steps) {
        return Map.of("userProfileId", id, "totalSteps", steps);
    }

    private static Map<String, Object> ranked(long id, int steps, int rank) {
        return Map.of("userProfileId", id, "totalSteps", steps, "currentRanking", rank);
    }
}
