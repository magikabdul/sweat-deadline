package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Polish titles and icons of the UI (frontend/src/format/names.ts); keep the two in step.
 */
final class ChallengeTitles {

    /** The weekly step challenge's level changes between weeks. */
    private static final Pattern WEEKLY_STEPS = Pattern.compile("^adhoc_steps_(\\d+)k$");

    private static final Pattern MONTH_SUFFIX = Pattern.compile("_\\d{4}_\\d{2}$");

    private static final Map<String, String> TITLES = Map.ofEntries(
        Map.entry("challenge_total_run_300km", "Bieganie – etap 4"),
        Map.entry("challenge_total_walk_92mi", "Chodzenie – etap 4"),
        Map.entry("challenge_total_25_likes", "Polubienia"),
        Map.entry("challenge_1000_meters_hiking", "Epickie wędrówki"),
        Map.entry("challenge_total_descent_500m", "Zbiegi biegowe"),
        Map.entry("challenge_total_walk_15_hours", "Czas na spacer"),
        Map.entry("challenge_total_strength_4hr", "Siłowe przyrosty"),
        Map.entry("challenge_4_strength", "Aktywność na żywo"),
        Map.entry("challenge_total_step_300k", "Miesiąc kroków"),
        Map.entry("challenge_cardio_3_hours", "Intensywne cardio"),
        Map.entry("challenge_total_run_50miles", "Bieg na 50 mil"),
        Map.entry("challenge_5_midday_activities", "Aktywność w południe"),
        Map.entry("challenge_walking_average_pace", "Szybki marsz"),
        Map.entry("challenge_total_8000_calories", "Spalanie kalorii"),
        Map.entry("challenge_walking_3_hours", "Spacery z pulsem"),
        Map.entry("challenge_12_days_of_fitness", "12 dni fitnessu"),
        Map.entry("challenge_total_activity_20", "Aktywny miesiąc"),
        Map.entry("challenge_hrv_balanced", "Zrównoważone HRV"),
        Map.entry("challenge_run_15k", "Bieg na 15 km"),
        Map.entry("challenge_body_battery", "Doładowanie Body Battery"),
        Map.entry("challenge_ciq_watchface", "Odkrywanie Connect IQ"),
        Map.entry("challenge_meditations", "Medytacje"),
        Map.entry("challenge_total_yoga_4hr", "Wojownik (joga)"),
        Map.entry("challenge_stress_level", "Niski poziom stresu"),
        Map.entry("challenge_pacepro_15_sec", "PacePro"),
        Map.entry("challenge_top_3_weekly_steps", "Podium kroków"),
        Map.entry("challenge_top_3_weeklysteps", "Podium kroków"),
        Map.entry("challenge_weekly_intensity", "Intensywny miesiąc"),
        Map.entry("challenge_walk_3mi", "Spacer weekendowy"),
        Map.entry("virtual_hike_appalachian_trail", "Szlak Appalachów"),
        Map.entry("virtual_climb_k2", "K2"));

    private static final Map<Integer, String> CATEGORY_ICONS = Map.ofEntries(
        Map.entry(1, "🏃"), Map.entry(4, "👟"), Map.entry(5, "🚶"), Map.entry(6, "🧘"), Map.entry(7, "🏋️"),
        Map.entry(8, "🥾"), Map.entry(9, "⚡"), Map.entry(11, "🫀"), Map.entry(12, "🥾"), Map.entry(13, "🏔️"),
        Map.entry(14, "🏅"), Map.entry(15, "💚"));

    /** Checked in this order, before the category. */
    private static final List<Map.Entry<String, String>> KEY_ICONS = List.of(
        Map.entry("calories", "🔥"), Map.entry("likes", "👍"), Map.entry("meditation", "🧘"),
        Map.entry("body_battery", "🔋"), Map.entry("stress", "😌"), Map.entry("hrv", "💓"), Map.entry("ciq", "⌚"),
        Map.entry("descent", "⛰️"));

    private static final String OTHER_ICON = "🏁";

    private ChallengeTitles() {
    }

    static String title(ChallengeView challenge) {
        return title(challenge.badgeKey(), challenge.name());
    }

    static String title(String badgeKey, String name) {
        return Optional.ofNullable(badgeKey)
            .map(ChallengeTitles::withoutMonth)
            .map(ChallengeTitles::titleOf)
            .orElse(name);
    }

    private static String titleOf(String key) {
        Matcher weekly = WEEKLY_STEPS.matcher(key);
        return weekly.matches() ? "Tygodniowe %s tys. kroków".formatted(weekly.group(1)) : TITLES.get(key);
    }

    static String icon(ChallengeView challenge) {
        return icon(challenge.badgeKey(), challenge.categoryId());
    }

    static String icon(String badgeKey, Integer categoryId) {
        String key = Optional.ofNullable(badgeKey).orElse("");
        return KEY_ICONS.stream()
            .filter(icon -> key.contains(icon.getKey()))
            .findFirst()
            .map(Map.Entry::getValue)
            .orElseGet(() -> categoryIcon(categoryId));
    }

    private static String categoryIcon(Integer categoryId) {
        return categoryId == null ? OTHER_ICON : CATEGORY_ICONS.getOrDefault(categoryId, OTHER_ICON);
    }

    private static String withoutMonth(String badgeKey) {
        return MONTH_SUFFIX.matcher(badgeKey).replaceFirst("");
    }
}
