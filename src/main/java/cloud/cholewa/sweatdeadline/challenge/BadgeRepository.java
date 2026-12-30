package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface BadgeRepository extends ReactiveCrudRepository<Badge, Long> {

    /** The badges the owner follows, the ones whose progress is read even when the badge was earned. */
    Flux<Badge> findByTrackedAtNotNullAndListedTrueOrderByTrackedAt();

    /** The followed badges the application first saw earned (again) after that moment, for the e-mails. */
    Flux<Badge> findByEarnedSeenAtGreaterThanAndTrackedAtNotNullAndListedTrueOrderByEarnedSeenAt(Instant since);

    /** Follows (or, with {@code null}, stops following) a badge; following also undoes "not interested". */
    @Modifying
    @Query("UPDATE badge SET tracked_at = :trackedAt, hidden_at = NULL WHERE id = :id")
    Mono<Long> setTrackedAt(long id, Instant trackedAt);

    /** Hides a badge for good (or, with {@code null}, brings it back); hiding also stops following. */
    @Modifying
    @Query("UPDATE badge SET hidden_at = :hiddenAt, tracked_at = NULL WHERE id = :id")
    Mono<Long> setHiddenAt(long id, Instant hiddenAt);
}
