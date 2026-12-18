package cloud.cholewa.sweatdeadline.challenge;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class ChallengeMapperTest {

    @Test
    void theDocumentedSampleMapsToTheModel() throws IOException {
        List<GarminChallenge> sample;
        try (InputStream in = getClass().getResourceAsStream("/garmin/non-completed.json")) {
            sample = JsonMapper.builder().build().readValue(in, new TypeReference<>() {
            });
        }

        Challenge steps = ChallengeMapper.describe(Challenge.builder(), sample.getFirst()).build();

        assertThat(steps.getName()).isEqualTo("December Step Month");
        assertThat(steps.getBadgeKey()).isEqualTo("challenge_total_step_300k_2026_12");
        assertThat(steps.getKind()).isEqualTo(ChallengeKind.CUMULATIVE);
        assertThat(steps.getUnit()).isEqualTo(ChallengeUnit.STEPS);
        assertThat(steps.getUnitId()).isEqualTo(5);
        assertThat(steps.getCategoryId()).isEqualTo(4);
        assertThat(steps.getGoal()).isEqualByComparingTo("300000");
        assertThat(steps.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(steps.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(sample.getFirst().badgeProgressValue()).isEqualByComparingTo("75000");

        Challenge oneTime = ChallengeMapper.describe(Challenge.builder(), sample.get(1)).build();
        assertThat(oneTime.getKind()).isEqualTo(ChallengeKind.ONE_TIME);
        assertThat(oneTime.getUnit()).isEqualTo(ChallengeUnit.NONE);
        assertThat(oneTime.getGoal()).isNull();
    }

    @Test
    void kindsAndUnits() {
        assertThat(ChallengeMapper.kind(List.of(4, 6), ChallengeUnit.STEPS)).isEqualTo(ChallengeKind.CUMULATIVE);
        assertThat(ChallengeMapper.kind(List.of(1), ChallengeUnit.DISTANCE_M)).isEqualTo(ChallengeKind.ONE_TIME);
        assertThat(ChallengeMapper.kind(null, ChallengeUnit.ELEVATION_M)).isEqualTo(ChallengeKind.CUMULATIVE);
        assertThat(ChallengeMapper.kind(List.of(4), ChallengeUnit.NONE)).isEqualTo(ChallengeKind.ONE_TIME);
        assertThat(ChallengeUnit.fromGarminId(12)).isEqualTo(ChallengeUnit.SWIM_M);
        assertThat(ChallengeUnit.fromGarminId(9)).isEqualTo(ChallengeUnit.ACTIVE_CALORIES);
        assertThat(ChallengeUnit.fromGarminId(10)).isEqualTo(ChallengeUnit.COUNT);
        assertThat(ChallengeUnit.fromGarminId(6)).isEqualTo(ChallengeUnit.UNKNOWN);
        assertThat(ChallengeMapper.kind(List.of(4), ChallengeUnit.COUNT)).isEqualTo(ChallengeKind.CUMULATIVE);
        assertThat(ChallengeUnit.fromGarminId(null)).isEqualTo(ChallengeUnit.UNKNOWN);
        assertThat(ChallengeMapper.goal(ChallengeKind.CUMULATIVE, java.math.BigDecimal.ZERO)).isNull();
    }

    @Test
    void garminDatesAreParsedLeniently() {
        assertThat(ChallengeMapper.date("2026-12-31T23:59:59.0")).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(ChallengeMapper.date("2026-12-31")).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(ChallengeMapper.date("31.12.2026")).isNull();
        assertThat(ChallengeMapper.date(null)).isNull();
        assertThat(ChallengeMapper.dateTime("2026-12-14T18:22:05.0")).isEqualTo(LocalDateTime.of(2026, 12, 14, 18, 22, 5));
        assertThat(ChallengeMapper.dateTime("2026-12-14 18:22:05")).isEqualTo(LocalDateTime.of(2026, 12, 14, 18, 22, 5));
        assertThat(ChallengeMapper.dateTime("2026-12-14Tsoon")).isEqualTo(LocalDateTime.of(2026, 12, 14, 0, 0));
        assertThat(ChallengeMapper.dateTime("")).isNull();
    }
}
