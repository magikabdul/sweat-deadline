package cloud.cholewa.sweatdeadline.challenge;

/** What a synchronisation read besides the challenges: the challenges not joined and the streaks and badges. */
record ExtraReads(AvailableRead available, BadgeRead badges) {

    /** Whether the list of challenges not joined was read, so that it is to be stored. */
    boolean availableRead() {
        return available.status() == SourceStatus.OK;
    }

    /** A refused list of challenges not joined (403, 429) makes the badge requests pointless too. */
    boolean stopsFurtherReads() {
        return available.status() == SourceStatus.SKIPPED
            || (available.failure() != null && available.failure().getFailure().stopsSynchronisation());
    }

    /** Records how each of the two reads went in the run. */
    SyncRun.SyncRunBuilder recordedIn(SyncRun.SyncRunBuilder builder) {
        return builder
            .availableStatus(available.status())
            .availableErrorCode(available.errorCode())
            .badgeProgressStatus(badges.status())
            .badgeProgressErrorCode(badges.errorCode());
    }
}
