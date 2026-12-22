package cloud.cholewa.sweatdeadline.challenge;

import java.util.List;

/**
 * The streaks and badges: the ones the owner follows, the others to choose from, and the ones they hid.
 */
public record BadgeList(List<BadgeView> tracked, List<BadgeView> candidates, List<BadgeView> hidden) {
}
