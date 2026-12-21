package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.util.function.Tuple2;

/**
 * Garmin badge challenges the owner has not joined: stores what the synchronisation read, lists what is still worth
 * joining and lets the owner hide a challenge for good (docs/domain/challenges.md, "Available challenges").
 *
 * <p>The application only reads: joining happens in Garmin Connect. A challenge the owner joined is a row of
 * {@code challenge} and never listed here.
 */
@Service
@RequiredArgsConstructor
public class AvailableChallengeService {

    private static final int SCALE = 3;

    private final AvailableChallengeRepository available;
    private final ChallengeRepository challenges;
    private final Clock clock;

    /** What may still be joined, running ones first, and what the owner hid. */
    public Mono<AvailableChallenges> list() {
        LocalDate today = LocalDate.now(clock);
        return Mono.zip(available.findAll().collectList(), joinedKeys())
            .map(rows -> split(rows, today));
    }

    /** Only the challenges to remind about: not hidden, not joined, not ended. */
    public Mono<List<AvailableView>> reminders() {
        return list().map(AvailableChallenges::available);
    }

    public Mono<AvailableView> hide(long id) {
        return change(id, clock.instant());
    }

    public Mono<AvailableView> restore(long id) {
        return change(id, null);
    }

    /**
     * Stores one successful read: what Garmin offers is listed, what it no longer offers is not, the hidden ones
     * stay hidden. Challenges the answer marks as joined are ignored.
     */
    Mono<Void> store(List<GarminChallenge> items, Instant now) {
        Map<String, GarminChallenge> offered = offered(items);
        return available.findAll().collectMap(AvailableChallenge::getGarminUuid)
            .flatMap(known -> save(known, offered, now));
    }

    private Mono<Void> save(Map<String, AvailableChallenge> known, Map<String, GarminChallenge> offered, Instant now) {
        return available.saveAll(rows(known, offered, now)).then();
    }

    private static boolean changed(long updated) {
        return updated > 0;
    }

    private Mono<AvailableView> change(long id, Instant hiddenAt) {
        LocalDate today = LocalDate.now(clock);
        return available.setHiddenAt(id, hiddenAt)
            .filter(AvailableChallengeService::changed)
            .flatMap(updated -> available.findById(id))
            .map(row -> view(row, today));
    }

    private Mono<Set<String>> joinedKeys() {
        return challenges.findAll()
            .filter(AvailableChallengeService::badge)
            .map(Challenge::getGarminUuid)
            .collect(Collectors.toSet());
    }

    private static boolean badge(Challenge challenge) {
        return challenge.getSource() == ChallengeSource.BADGE;
    }

    private static AvailableChallenges split(Tuple2<List<AvailableChallenge>, Set<String>> read, LocalDate today) {
        Set<String> joined = read.getT2();
        List<AvailableChallenge> offered = read.getT1().stream()
            .filter(row -> offerable(row, joined, today))
            .toList();
        return new AvailableChallenges(views(offered, AvailableChallengeService::visible, today),
            views(offered, AvailableChallengeService::hidden, today));
    }

    private static boolean offerable(AvailableChallenge row, Set<String> joined, LocalDate today) {
        boolean ended = row.getEndDate() != null && row.getEndDate().isBefore(today);
        return row.isListed() && !ended && !joined.contains(row.getGarminUuid());
    }

    private static boolean visible(AvailableChallenge row) {
        return row.getHiddenAt() == null;
    }

    private static boolean hidden(AvailableChallenge row) {
        return row.getHiddenAt() != null;
    }

    private static List<AvailableView> views(List<AvailableChallenge> rows, Predicate<AvailableChallenge> filter,
                                             LocalDate today) {
        return rows.stream()
            .filter(filter)
            .map(row -> view(row, today))
            .sorted(Comparator.comparing(AvailableView::phase).reversed()
                .thenComparing(AvailableView::startDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(AvailableView::name))
            .toList();
    }

    static AvailableView view(AvailableChallenge row, LocalDate today) {
        boolean upcoming = row.getStartDate() != null && today.isBefore(row.getStartDate());
        LocalDate from = upcoming ? row.getStartDate() : today;
        Long left = row.getEndDate() == null ? null : ChronoUnit.DAYS.between(from, row.getEndDate()) + 1;
        Long all = total(row);
        return new AvailableView(row.getId(), row.getName(), row.getBadgeKey(), row.getCategoryId(), row.getUnit(),
            row.getUnitId(), row.getGoal(), row.getStartDate(), row.getEndDate(),
            upcoming ? ChallengePhase.UPCOMING : ChallengePhase.RUNNING,
            upcoming ? ChronoUnit.DAYS.between(today, row.getStartDate()) : null,
            running(row, today), left, perDay(row.getGoal(), left), perDay(row.getGoal(), all),
            row.getFirstSeenAt(), row.getHiddenAt());
    }

    private static Long running(AvailableChallenge row, LocalDate today) {
        boolean started = row.getStartDate() != null && !today.isBefore(row.getStartDate());
        return started ? ChronoUnit.DAYS.between(row.getStartDate(), today) : null;
    }

    private static Long total(AvailableChallenge row) {
        boolean dated = row.getStartDate() != null && row.getEndDate() != null;
        return dated ? ChronoUnit.DAYS.between(row.getStartDate(), row.getEndDate()) + 1 : null;
    }

    private static BigDecimal perDay(BigDecimal goal, Long days) {
        boolean known = goal != null && days != null && days > 0;
        return known ? goal.divide(BigDecimal.valueOf(days), SCALE, RoundingMode.HALF_UP) : null;
    }

    private static Map<String, GarminChallenge> offered(List<GarminChallenge> items) {
        Map<String, GarminChallenge> unique = new LinkedHashMap<>();
        items.stream()
            .filter(AvailableChallengeService::notJoined)
            .forEach(item -> unique.putIfAbsent(item.uuid(), item));
        return unique;
    }

    private static boolean notJoined(GarminChallenge item) {
        return item.uuid() != null && !Boolean.TRUE.equals(item.userJoined());
    }

    private static List<AvailableChallenge> rows(Map<String, AvailableChallenge> known,
                                                 Map<String, GarminChallenge> offered, Instant now) {
        Stream<AvailableChallenge> listed = offered.values().stream()
            .map(item -> listed(known.get(item.uuid()), item, now));
        Stream<AvailableChallenge> gone = known.values().stream()
            .filter(row -> noLongerOffered(row, offered))
            .map(AvailableChallengeService::unlisted);
        return Stream.concat(listed, gone).toList();
    }

    private static boolean noLongerOffered(AvailableChallenge row, Map<String, GarminChallenge> offered) {
        return row.isListed() && !offered.containsKey(row.getGarminUuid());
    }

    private static AvailableChallenge unlisted(AvailableChallenge row) {
        return row.toBuilder().listed(false).build();
    }

    private static AvailableChallenge listed(AvailableChallenge existing, GarminChallenge item, Instant now) {
        AvailableChallenge.AvailableChallengeBuilder builder = existing == null
            ? AvailableChallenge.builder().garminUuid(item.uuid()).firstSeenAt(now)
            : existing.toBuilder();
        return describe(builder, item).listed(true).lastSeenAt(now).build();
    }

    private static AvailableChallenge.AvailableChallengeBuilder describe(AvailableChallenge.AvailableChallengeBuilder target,
                                                                         GarminChallenge item) {
        ChallengeUnit unit = ChallengeUnit.fromGarminId(item.badgeUnitId());
        ChallengeKind kind = ChallengeMapper.kind(item.badgeTypeIds(), unit);
        return target
            .name(item.badgeChallengeName() != null ? item.badgeChallengeName() : item.uuid())
            .badgeKey(item.badgeKey())
            .categoryId(item.challengeCategoryId())
            .unit(unit)
            .unitId(item.badgeUnitId())
            .goal(ChallengeMapper.goal(kind, item.badgeTargetValue()))
            .startDate(ChallengeMapper.date(item.startDate()))
            .endDate(ChallengeMapper.date(item.endDate()));
    }
}
