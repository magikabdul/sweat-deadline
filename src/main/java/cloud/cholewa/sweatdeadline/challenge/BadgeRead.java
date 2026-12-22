package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminException;

/** The badge lists as one synchronisation read them; a null status means they were not due. */
record BadgeRead(SourceStatus status, GarminException failure, String errorCode) {

    /** The code of a failure that is not Garmin's (the badges could not be stored); no Garmin failure matches it. */
    static final String INTERNAL = "INTERNAL";

    static BadgeRead ok() {
        return new BadgeRead(SourceStatus.OK, null, null);
    }

    static BadgeRead failed(GarminException failure) {
        return new BadgeRead(SourceStatus.FAILED, failure, failure.getFailure().name());
    }

    /** Any other failure of the read or of the write, such as the database refusing a row. */
    static BadgeRead failedInternally() {
        return new BadgeRead(SourceStatus.FAILED, null, INTERNAL);
    }

    static BadgeRead skipped() {
        return new BadgeRead(SourceStatus.SKIPPED, null, null);
    }

    static BadgeRead notDue() {
        return new BadgeRead(null, null, null);
    }
}
