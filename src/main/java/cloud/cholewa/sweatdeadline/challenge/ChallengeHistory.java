package cloud.cholewa.sweatdeadline.challenge;

import java.util.List;

/**
 * One challenge with its progress day by day, from its first reading.
 */
public record ChallengeHistory(ChallengeView challenge, List<DayProgress> days) {
}
