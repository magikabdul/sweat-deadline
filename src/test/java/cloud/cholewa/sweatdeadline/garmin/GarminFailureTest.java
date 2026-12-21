package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class GarminFailureTest {

    @Test
    void everyFailureTellsTheOwnerWhetherToLogInWaitOrFixTheCode() {
        assertThat(GarminFailure.LOGIN_REQUIRED.problem()).isEqualTo(GarminProblem.LOGIN);
        assertThat(GarminFailure.NO_TOKENS.problem()).isEqualTo(GarminProblem.LOGIN);
        assertThat(GarminFailure.NOT_CONFIGURED.problem()).isEqualTo(GarminProblem.LOGIN);
        assertThat(GarminFailure.FORBIDDEN.problem()).isEqualTo(GarminProblem.REFUSED);
        assertThat(GarminFailure.RATE_LIMITED.problem()).isEqualTo(GarminProblem.REFUSED);
        assertThat(GarminFailure.UNAVAILABLE.problem()).isEqualTo(GarminProblem.REFUSED);
        assertThat(GarminFailure.BAD_RESPONSE.problem()).isEqualTo(GarminProblem.CHANGED);
        assertThat(GarminFailure.NOT_FOUND.problem()).isEqualTo(GarminProblem.CHANGED);
    }

    @Test
    void aStoredNameIsParsedBackAndForeignCodesAreNot() {
        assertThat(Arrays.stream(GarminFailure.values()).map(GarminFailure::name).map(GarminFailure::parse).toList())
            .isNotEmpty()
            .allSatisfy(parsed -> assertThat(parsed).isPresent());
        assertThat(GarminFailure.parse("INTERNAL")).isEmpty();
        assertThat(GarminFailure.parse(null)).isEmpty();
    }
}
