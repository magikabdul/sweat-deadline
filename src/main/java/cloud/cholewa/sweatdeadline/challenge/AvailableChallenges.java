package cloud.cholewa.sweatdeadline.challenge;

import java.util.List;

/**
 * The reminder list: what the owner may still join, and what they chose to hide.
 */
public record AvailableChallenges(List<AvailableView> available, List<AvailableView> hidden) {
}
