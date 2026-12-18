package cloud.cholewa.sweatdeadline.report;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.challenge.ChallengeUnit;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PolishFormatTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        DISTANCE_M      | 12340   | 12,3 km
        SWIM_M          | 800     | 800 m
        SWIM_M          | 1500    | 1,5 km
        ELEVATION_M     | 1234    | 1 234 m
        SECONDS         | 5400    | 1 h 30 min
        SECONDS         | 7200    | 2 h
        SECONDS         | 90      | 1 min 30 s
        SECONDS         | 900     | 15 min
        SECONDS         | 45      | 45 s
        ACTIVE_CALORIES | 8000    | 8 000 kcal
        STEPS           | 1       | 1 krok
        STEPS           | 23      | 23 kroki
        STEPS           | 12      | 12 kroków
        STEPS           | 9523.81 | 9 524 kroków
        ACTIVITIES      | 0.33    | 0,33 aktywności
        DAYS            | 1       | 1 dzień
        LIKES           | 2       | 2 polubienia
        COUNT           | 2       | 2
        UNKNOWN         | 1.5     | 1,5 (jednostka nieznana)
        """)
    void writesAmountsAsTheUiDoes(ChallengeUnit unit, BigDecimal value, String expected) {
        // the thousands separator is a no-break space
        assertThat(PolishFormat.amount(value, unit).replace('\u00a0', ' ')).isEqualTo(expected);
    }

    @Test
    void signsAChange() {
        assertThat(PolishFormat.signed(BigDecimal.valueOf(2000), ChallengeUnit.DISTANCE_M)).isEqualTo("+2 km");
        assertThat(PolishFormat.signed(BigDecimal.valueOf(-1), ChallengeUnit.DAYS)).isEqualTo("−1 dzień");
        assertThat(PolishFormat.signed(BigDecimal.ZERO, ChallengeUnit.COUNT)).isEqualTo("0");
    }
}
