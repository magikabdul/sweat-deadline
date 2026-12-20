package cloud.cholewa.sweatdeadline.challenge;

import java.time.LocalDate;
import java.util.Collection;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface ChallengeSnapshotRepository extends ReactiveCrudRepository<ChallengeSnapshot, Long> {

    Flux<ChallengeSnapshot> findByChallengeIdOrderBySyncedAt(Long challengeId);

    /** The latest two readings of a challenge, newest first. */
    Flux<ChallengeSnapshot> findTop2ByChallengeIdOrderBySyncedAtDesc(Long challengeId);

    @Query("""
        SELECT * FROM challenge_snapshot
        WHERE challenge_id IN (:challengeIds) AND progress_date <= :date
        ORDER BY challenge_id, synced_at""")
    Flux<ChallengeSnapshot> findUpTo(Collection<Long> challengeIds, LocalDate date);

    @Query("""
        SELECT DISTINCT ON (challenge_id) * FROM challenge_snapshot
        WHERE challenge_id IN (:challengeIds)
        ORDER BY challenge_id, synced_at DESC""")
    Flux<ChallengeSnapshot> findLatest(Collection<Long> challengeIds);
}
