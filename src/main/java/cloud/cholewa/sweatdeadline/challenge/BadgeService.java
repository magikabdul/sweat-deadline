package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.model.GarminBadge;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

/**
 * Streaks and badges: stores what the synchronisation read, lists the badges to choose from and lets the owner follow
 * or hide them (docs/domain/badges.md). Only the followed ones go into the morning e-mail.
 *
 * <p>The application only reads: the badges are earned in Garmin Connect.
 */
@Service
@RequiredArgsConstructor
public class BadgeService {

    /** The e-mail names the badges closest to their target, not all of them. */
    static final int REPORTED = 3;
    /** The progress of an earned badge costs a request each, so only this many followed ones are read. */
    static final int MAX_DETAILS = 10;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 3;

    private final BadgeRepository badges;
    private final Clock clock;
    private final TransactionalOperator transaction;

    /** What the owner follows, may still choose from, and hid. */
    public Mono<BadgeList> list() {
        return badges.findAll()
            .filter(Badge::isListed)
            .collectList()
            .map(BadgeService::split);
    }

    /** The followed badges with a known progress that are closest to their target, for the morning e-mail. */
    public Mono<List<BadgeView>> reported() {
        return list().map(BadgeList::tracked).map(BadgeService::closest);
    }

    /** The followed badges the application first saw earned after that moment, for the e-mails. */
    public Mono<List<BadgeView>> earnedSince(Instant since) {
        return badges.findByEarnedSeenAtGreaterThanAndTrackedAtNotNullAndListedTrueOrderByEarnedSeenAt(since)
            .map(BadgeService::view)
            .collectList();
    }

    public Mono<BadgeView> track(long id) {
        return change(badges.setTrackedAt(id, clock.instant()), id);
    }

    public Mono<BadgeView> untrack(long id) {
        return change(badges.setTrackedAt(id, null), id);
    }

    public Mono<BadgeView> hide(long id) {
        return change(badges.setHiddenAt(id, clock.instant()), id);
    }

    public Mono<BadgeView> restore(long id) {
        return change(badges.setHiddenAt(id, null), id);
    }

    /**
     * The followed earned badges whose progress is to be read: only {@code detail} has it. Never more than
     * {@value #MAX_DETAILS}, the longest followed first.
     */
    Mono<List<Long>> followedEarned(List<GarminBadge> earned) {
        List<Long> repeatable = earned.stream()
            .filter(BadgeService::earnedWorth)
            .map(GarminBadge::badgeId)
            .toList();
        return badges.findByTrackedAtNotNullAndListedTrueOrderByTrackedAt()
            .map(Badge::getGarminBadgeId)
            .filter(repeatable::contains)
            .take(MAX_DETAILS)
            .collectList();
    }

    /**
     * Stores one successful read in a transaction of its own, so that a failing row leaves nothing half written: what
     * Garmin lists is listed, what it no longer lists is not, the decisions of the owner stay.
     */
    Mono<Void> store(BadgeLists lists, Instant now) {
        Map<Long, Badge> read = read(lists, now);
        return transaction.transactional(badges.findAll().collectMap(Badge::getGarminBadgeId)
            .flatMap(known -> save(known, read, now)));
    }

    private Mono<Void> save(Map<Long, Badge> known, Map<Long, Badge> read, Instant now) {
        return badges.saveAll(rows(known, read, now)).then();
    }

    private Mono<BadgeView> change(Mono<Long> update, long id) {
        return update
            .filter(BadgeService::changed)
            .flatMap(updated -> badges.findById(id))
            .map(BadgeService::view);
    }

    private static boolean changed(long updated) {
        return updated > 0;
    }

    /** The badges to keep, by Garmin's id; an earned badge wins over the same one still listed as available. */
    private static Map<Long, Badge> read(BadgeLists lists, Instant now) {
        Map<Long, Badge> read = new LinkedHashMap<>();
        lists.earned().stream().filter(BadgeService::earnedWorth).forEach(badge -> keep(read, earned(badge, lists, now)));
        lists.available().stream().filter(BadgeService::availableWorth).forEach(badge -> keep(read, available(badge, now)));
        return read;
    }

    private static boolean earnedWorth(GarminBadge badge) {
        return BadgeMapper.worthFollowing(badge, true);
    }

    private static boolean availableWorth(GarminBadge badge) {
        return BadgeMapper.worthFollowing(badge, false);
    }

    private static void keep(Map<Long, Badge> read, Badge badge) {
        read.putIfAbsent(badge.getGarminBadgeId(), badge);
    }

    private static Badge earned(GarminBadge badge, BadgeLists lists, Instant now) {
        GarminBadge detail = lists.details().get(badge.badgeId());
        BigDecimal progress = detail == null ? null : detail.badgeProgressValue();
        return BadgeMapper.describe(Badge.builder(), badge, progress, now).build();
    }

    private static Badge available(GarminBadge badge, Instant now) {
        return BadgeMapper.describe(Badge.builder(), badge, badge.badgeProgressValue(), now).build();
    }

    private List<Badge> rows(Map<Long, Badge> known, Map<Long, Badge> read, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        Stream<Badge> listed = read.values().stream().map(badge -> merged(known, badge, now, today));
        Stream<Badge> gone = known.values().stream()
            .filter(row -> noLongerRead(row, read))
            .map(BadgeService::unlisted);
        return Stream.concat(listed, gone).toList();
    }

    private static boolean noLongerRead(Badge row, Map<Long, Badge> read) {
        return row.isListed() && !read.containsKey(row.getGarminBadgeId());
    }

    private static Badge unlisted(Badge row) {
        return row.toBuilder().listed(false).build();
    }

    /** The read badge on top of the stored row, which keeps its id and the day it was first seen. */
    private static Badge merged(Map<Long, Badge> known, Badge read, Instant now, LocalDate today) {
        Badge existing = known.get(read.getGarminBadgeId());
        Badge.BadgeBuilder merged = read.toBuilder().earnedSeenAt(EarnedSeen.ofBadge(existing, read, now, today));
        return existing == null
            ? merged.firstSeenAt(now).build()
            : merged.id(existing.getId()).firstSeenAt(existing.getFirstSeenAt()).build();
    }

    private static BadgeList split(List<Badge> rows) {
        return new BadgeList(views(rows, BadgeService::tracked), views(rows, BadgeService::candidate),
            views(rows, BadgeService::hidden));
    }

    private static boolean tracked(Badge row) {
        return row.getTrackedAt() != null && row.getHiddenAt() == null;
    }

    private static boolean hidden(Badge row) {
        return row.getHiddenAt() != null;
    }

    private static boolean candidate(Badge row) {
        return row.getTrackedAt() == null && row.getHiddenAt() == null;
    }

    private static List<BadgeView> views(List<Badge> rows, Predicate<Badge> filter) {
        return rows.stream()
            .filter(filter)
            .map(BadgeService::view)
            .sorted(Comparator.comparing(BadgeView::percent, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(BadgeView::name))
            .toList();
    }

    private static boolean progressKnown(BadgeView view) {
        return view.percent() != null;
    }

    private static List<BadgeView> closest(List<BadgeView> tracked) {
        return tracked.stream()
            .filter(BadgeService::progressKnown)
            .limit(REPORTED)
            .toList();
    }

    static BadgeView view(Badge row) {
        BigDecimal progress = row.getProgress();
        return new BadgeView(row.getId(), row.getName(), row.getBadgeKey(), row.getCategoryId(), row.getUnit(),
            row.getUnitId(), row.getTarget(), progress, percent(progress, row.getTarget()),
            remaining(progress, row.getTarget()), row.isRepeatable(), row.getEarnedNumber(), row.getEarnedDate(),
            row.getProgressReadAt(), row.getTrackedAt(), row.getHiddenAt());
    }

    private static Integer percent(BigDecimal progress, BigDecimal target) {
        if (progress == null) {
            return null;
        }
        BigDecimal percent = progress.multiply(HUNDRED).divide(target, 0, RoundingMode.FLOOR);
        return percent.min(HUNDRED).intValue();
    }

    private static BigDecimal remaining(BigDecimal progress, BigDecimal target) {
        return progress == null ? null : target.subtract(progress).max(BigDecimal.ZERO).setScale(SCALE, RoundingMode.HALF_UP);
    }
}
