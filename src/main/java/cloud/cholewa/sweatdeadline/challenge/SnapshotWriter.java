package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Stores what one synchronisation read about one challenge. */
@Component
@RequiredArgsConstructor
class SnapshotWriter {

    private final ChallengeSnapshotRepository snapshots;
    private final DayClosing dayClosing;

    /** A challenge as the run {@code syncRunId} read it. */
    record Reading(Long syncRunId, Instant syncedAt, LocalDate today, Challenge challenge, GarminChallenge item,
                   SnapshotSource source) {
    }

    /** Snapshots written and how many of them differ from the reading before. */
    record Written(int snapshots, int changed) {

        static final Written NOTHING = new Written(0, 0);

        Written plus(Written other) {
            return new Written(snapshots + other.snapshots, changed + other.changed);
        }
    }

    Mono<Written> write(Reading reading) {
        ChallengeSnapshot snapshot = snapshot(reading);
        return snapshots.findTop2ByChallengeIdOrderBySyncedAtDesc(snapshot.getChallengeId())
            .collectList()
            .flatMap(latest -> store(snapshot, latest));
    }

    private ChallengeSnapshot snapshot(Reading reading) {
        LocalDate progressDate = progressDate(reading.challenge(), reading.today());
        return ChallengeSnapshot.builder()
            .challengeId(reading.challenge().getId())
            .syncRunId(reading.syncRunId())
            .syncedAt(reading.syncedAt())
            .progressDate(progressDate)
            .closesDay(dayClosing.closes(reading.syncedAt(), progressDate))
            .progress(reading.item().badgeProgressValue())
            .earned(reading.item().badgeEarnedDate() != null)
            .source(reading.source())
            .build();
    }

    /**
     * While nothing changes, a day keeps only the first and the latest of the equal readings: the latest one moves
     * forward instead of a third being added (docs/domain/challenges.md, "Automatic refresh").
     */
    private Mono<Written> store(ChallengeSnapshot reading, List<ChallengeSnapshot> latest) {
        boolean changed = latest.isEmpty() || !sameValue(latest.getFirst(), reading);
        boolean repeated = latest.size() == 2 && latest.stream().allMatch(earlier -> sameReading(earlier, reading));
        ChallengeSnapshot row = repeated ? reading.toBuilder().id(latest.getFirst().getId()).build() : reading;
        return snapshots.save(row).thenReturn(new Written(1, changed ? 1 : 0));
    }

    private static boolean sameValue(ChallengeSnapshot earlier, ChallengeSnapshot reading) {
        return earlier.getProgress().compareTo(reading.getProgress()) == 0 && earlier.isEarned() == reading.isEarned();
    }

    private static boolean sameReading(ChallengeSnapshot earlier, ChallengeSnapshot reading) {
        return sameValue(earlier, reading)
            && earlier.getProgressDate().equals(reading.getProgressDate())
            && earlier.isClosesDay() == reading.isClosesDay()
            && earlier.getSource() == reading.getSource();
    }

    /**
     * The day a reading belongs to: today, but never after the challenge's end date (or, without dates, the day
     * it was earned), so a final value read the next morning closes the challenge's last day.
     */
    static LocalDate progressDate(Challenge challenge, LocalDate today) {
        if (challenge.getEndDate() != null) {
            return challenge.getEndDate().isBefore(today) ? challenge.getEndDate() : today;
        }
        if (challenge.getState() == ChallengeState.ENDED && challenge.getEarnedAt() != null
            && challenge.getEarnedAt().toLocalDate().isBefore(today)) {
            return challenge.getEarnedAt().toLocalDate();
        }
        return today;
    }
}
