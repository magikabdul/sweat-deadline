package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.model.GarminBadge;
import java.util.List;
import java.util.Map;

/**
 * What one read of the badge lists brought: the badges not earned yet, the earned ones, and the current progress of
 * the earned badges the owner follows (the lists carry none for them), by Garmin's badge id.
 */
record BadgeLists(List<GarminBadge> available, List<GarminBadge> earned, Map<Long, GarminBadge> details) {
}
