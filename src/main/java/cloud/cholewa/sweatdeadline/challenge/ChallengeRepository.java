package cloud.cholewa.sweatdeadline.challenge;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ChallengeRepository extends ReactiveCrudRepository<Challenge, Long> {

    Mono<Challenge> findBySourceAndGarminUuid(ChallengeSource source, String garminUuid);

    Flux<Challenge> findByState(ChallengeState state);
}
