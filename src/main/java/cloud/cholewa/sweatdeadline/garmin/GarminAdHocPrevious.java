package cloud.cholewa.sweatdeadline.garmin;

import cloud.cholewa.sweatdeadline.garmin.model.GarminAdHocChallenges;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code /challenge-service/challenge/previous}, whose shape has not been seen yet: an object with the same
 * {@code challengeDTOs} as the running challenges, or a bare array, is accepted. Only the wanted weeks are read, and
 * only when they hold everything a final result needs.
 */
final class GarminAdHocPrevious {

    private static final String LIST = "challengeDTOs";
    private static final String ID = "challengeId";
    private static final String LEVEL = "challengeLevelDTO";
    private static final String PLAYERS = "players";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private GarminAdHocPrevious() {
    }

    static List<GarminChallenge> of(Object answer, Set<String> wanted, long ownerId) {
        List<GarminAdHocChallenges.Challenge> items = entries(answer).stream()
            .filter(entry -> isWanted(entry, wanted))
            .map(GarminAdHocPrevious::read)
            .toList();
        return GarminAdHoc.of(new GarminAdHocChallenges(items), ownerId).stream()
            .filter(GarminAdHoc::completeResult)
            .toList();
    }

    /** The field names of the answer, of its first entry, its level and players; never a value. */
    static String shape(Object answer) {
        List<?> list = switch (answer) {
            case Map<?, ?> map when map.get(LIST) instanceof List<?> items -> items;
            case List<?> items -> items;
            default -> List.of();
        };
        String top = answer instanceof Map<?, ?> map ? "the fields " + names(map) : "a " + answer.getClass().getSimpleName();
        return list.stream().findFirst().map(first -> withEntry(top, first)).orElse(top);
    }

    private static String withEntry(String top, Object entry) {
        return top + "; an entry has " + entryShape(entry);
    }

    private static String entryShape(Object entry) {
        if (!(entry instanceof Map<?, ?> map)) {
            return "no fields";
        }
        return "%s; its level %s; a player %s".formatted(names(map), names(map.get(LEVEL)), names(first(map.get(PLAYERS))));
    }

    private static Object first(Object value) {
        return value instanceof List<?> list && !list.isEmpty() ? list.getFirst() : null;
    }

    private static String names(Object value) {
        return value instanceof Map<?, ?> map
            ? map.keySet().stream().map(String::valueOf).sorted().collect(Collectors.joining(", ", "[", "]"))
            : "[]";
    }

    private static List<?> entries(Object answer) {
        return switch (answer) {
            case Map<?, ?> map when map.get(LIST) instanceof List<?> items -> items;
            case List<?> items -> items;
            default -> throw new GarminException(GarminFailure.BAD_RESPONSE,
                "Garmin ended ad-hoc challenges answered without a challenge list");
        };
    }

    private static boolean isWanted(Object entry, Set<String> wanted) {
        return entry instanceof Map<?, ?> map && wanted.contains(Objects.toString(map.get(ID)));
    }

    private static GarminAdHocChallenges.Challenge read(Object entry) {
        try {
            return MAPPER.convertValue(entry, GarminAdHocChallenges.Challenge.class);
        } catch (JacksonException | IllegalArgumentException e) {
            // the message may quote values, so only the type is passed on
            throw new GarminException(GarminFailure.BAD_RESPONSE,
                "Garmin ended ad-hoc challenge is unreadable: " + e.getClass().getSimpleName());
        }
    }
}
