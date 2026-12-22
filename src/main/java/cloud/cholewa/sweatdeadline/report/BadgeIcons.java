package cloud.cholewa.sweatdeadline.report;

import java.util.List;
import java.util.Map;

/** A glyph for a streak or badge: by a telling part of its key first, then by Garmin's badge category. */
final class BadgeIcons {

    private static final String OTHER = "🏅";
    private static final List<Map.Entry<String, String>> KEY_ICONS = List.of(
        Map.entry("sleep", "😴"), Map.entry("yoga", "🧘"), Map.entry("step", "👟"), Map.entry("walk", "🚶"),
        Map.entry("run", "🏃"), Map.entry("swim", "🏊"), Map.entry("cycl", "🚴"), Map.entry("hike", "🥾"));
    private static final Map<Integer, String> CATEGORY_ICONS = Map.ofEntries(
        Map.entry(1, "🏃"), Map.entry(2, "🏃"), Map.entry(3, "🚴"), Map.entry(4, "🏁"), Map.entry(5, "👟"),
        Map.entry(6, "📱"), Map.entry(7, "💤"), Map.entry(8, "🚴"), Map.entry(9, "🤿"), Map.entry(10, "⛳"));

    private BadgeIcons() {
    }

    private static String byCategory(Integer categoryId) {
        return categoryId == null ? OTHER : CATEGORY_ICONS.getOrDefault(categoryId, OTHER);
    }

    static String icon(String badgeKey, Integer categoryId) {
        String key = badgeKey == null ? "" : badgeKey;
        return KEY_ICONS.stream()
            .filter(entry -> key.contains(entry.getKey()))
            .map(Map.Entry::getValue)
            .findFirst()
            .orElseGet(() -> byCategory(categoryId));
    }
}
