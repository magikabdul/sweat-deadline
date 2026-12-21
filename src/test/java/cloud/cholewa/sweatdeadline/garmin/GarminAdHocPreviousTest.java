package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GarminAdHocPreviousTest {

    private static final long OWNER = 42L;

    private final Map<String, Object> week = Map.of(
        "challengeId", 1,
        "challengeLevelDTO", Map.of("key", "40K", "expectedStepCount", 40000),
        "startTimeInTimezone", "2026-12-14T00:00:00.0",
        "endTimeInTimezone", "2026-12-21T00:00:00.0",
        "players", List.of(Map.of("userProfileId", OWNER, "totalSteps", 100, "currentRanking", 3)));

    @Test
    void readsTheWantedWeekFromAListOrAnObject() {
        assertThat(GarminAdHocPrevious.of(List.of(week), Set.of("1"), OWNER)).singleElement()
            .satisfies(found -> assertThat(found.standing().rank()).isEqualTo(3));
        assertThat(GarminAdHocPrevious.of(Map.of("challengeDTOs", List.of(week)), Set.of("1"), OWNER)).hasSize(1);
        assertThat(GarminAdHocPrevious.of(List.of(week, "noise"), Set.of("2"), OWNER)).isEmpty();
    }

    @Test
    void anAnswerWithoutAListOrAnUnreadableWeekIsABadResponse() {
        Set<String> wanted = Set.of("1");
        Map<String, List<Object>> noList = Map.of("items", List.of());
        List<Object> unreadable = List.of(Map.of("challengeId", 1, "players", "none"));
        assertThatThrownBy(() -> GarminAdHocPrevious.of(noList, wanted, OWNER))
            .isInstanceOf(GarminException.class);
        assertThatThrownBy(() -> GarminAdHocPrevious.of(unreadable, wanted, OWNER))
            .isInstanceOfSatisfying(GarminException.class, e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.BAD_RESPONSE));
    }

    @Test
    void namesTheFieldsWithoutTheirValues() {
        assertThat(GarminAdHocPrevious.shape(Map.of("challengeDTOs", List.of(week)))).isEqualTo(
            "the fields [challengeDTOs]; an entry has [challengeId, challengeLevelDTO, endTimeInTimezone, players, "
                + "startTimeInTimezone]; its level [expectedStepCount, key]; a player [currentRanking, totalSteps, userProfileId]");
        assertThat(GarminAdHocPrevious.shape("text")).isEqualTo("a String");
        assertThat(GarminAdHocPrevious.shape(List.of("text"))).contains("no fields");
    }
}
