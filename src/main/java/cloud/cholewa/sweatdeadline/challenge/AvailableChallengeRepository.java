package cloud.cholewa.sweatdeadline.challenge;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;

public interface AvailableChallengeRepository extends ReactiveCrudRepository<AvailableChallenge, Long> {
}
