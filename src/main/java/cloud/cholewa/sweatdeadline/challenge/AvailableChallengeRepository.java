package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import reactor.core.publisher.Mono;

public interface AvailableChallengeRepository extends ReactiveCrudRepository<AvailableChallenge, Long> {

    /** Writes only the owner's decision; the synchronisation never touches this column. */
    @Modifying
    @Query("UPDATE available_challenge SET hidden_at = :hiddenAt WHERE id = :id")
    Mono<Long> setHiddenAt(long id, Instant hiddenAt);
}
