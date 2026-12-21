package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.model.GarminStanding;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * The owner's place in the weekly step ranking and the distance to the podium's edge.
 *
 * @param rivalSteps the 3rd place's total from below the podium, the best total below it from on it; {@code null}
 *                   when there is no such player
 * @param gap        on the podium the lead over {@code rivalSteps}, otherwise the steps missing to it (at least 1);
 *                   {@code null} without {@code rivalSteps}
 * @param finalAt    when the place of an ended week was recorded as final; {@code null} while it is not final
 */
public record Standing(int rank, boolean onPodium, BigDecimal rivalSteps, BigDecimal gap, Instant finalAt) {

    static Standing of(Challenge challenge, BigDecimal progress) {
        if (challenge.getRanking() == null) {
            return null;
        }
        boolean onPodium = onPodium(challenge.getRanking());
        BigDecimal rival = challenge.getRivalProgress();
        BigDecimal own = progress != null ? progress : BigDecimal.ZERO;
        return new Standing(challenge.getRanking(), onPodium, rival, gap(onPodium, own, rival), challenge.getRankingFinalAt());
    }

    static boolean onPodium(int rank) {
        return rank <= GarminStanding.PODIUM_PLACES;
    }

    private static BigDecimal gap(boolean onPodium, BigDecimal own, BigDecimal rival) {
        if (rival == null) {
            return null;
        }
        return onPodium ? own.subtract(rival).max(BigDecimal.ZERO) : rival.subtract(own).max(BigDecimal.ONE);
    }
}
