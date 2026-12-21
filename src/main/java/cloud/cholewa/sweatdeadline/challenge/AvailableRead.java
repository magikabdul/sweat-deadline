package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminException;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.util.List;

/** The list of badge challenges not joined, as one synchronisation read it; a null status means it was not due. */
record AvailableRead(SourceStatus status, List<GarminChallenge> items, GarminException failure) {

    static AvailableRead ok(List<GarminChallenge> items) {
        return new AvailableRead(SourceStatus.OK, items, null);
    }

    static AvailableRead failed(GarminException failure) {
        return new AvailableRead(SourceStatus.FAILED, List.of(), failure);
    }

    static AvailableRead skipped() {
        return new AvailableRead(SourceStatus.SKIPPED, List.of(), null);
    }

    static AvailableRead notDue() {
        return new AvailableRead(null, List.of(), null);
    }

    String errorCode() {
        return failure == null ? null : failure.getFailure().name();
    }
}
