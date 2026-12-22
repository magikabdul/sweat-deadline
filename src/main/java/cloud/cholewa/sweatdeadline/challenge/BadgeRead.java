package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminException;

/** The badge lists as one synchronisation read them; a null status means they were not due. */
record BadgeRead(SourceStatus status, GarminException failure) {

    static BadgeRead ok() {
        return new BadgeRead(SourceStatus.OK, null);
    }

    static BadgeRead failed(GarminException failure) {
        return new BadgeRead(SourceStatus.FAILED, failure);
    }

    static BadgeRead skipped() {
        return new BadgeRead(SourceStatus.SKIPPED, null);
    }

    static BadgeRead notDue() {
        return new BadgeRead(null, null);
    }

    String errorCode() {
        return failure == null ? null : failure.getFailure().name();
    }
}
