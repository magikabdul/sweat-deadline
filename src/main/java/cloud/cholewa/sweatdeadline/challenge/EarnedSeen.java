package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * When the application first learned that a challenge or a badge was earned. Garmin only says when the goal was
 * reached, which can be well before the watch uploaded it, so the e-mails go by this moment instead
 * (docs/reports/morning-email.md).
 */
final class EarnedSeen {

    /** A badge that appears already earned counts as news only if it was earned this recently, in days. */
    private static final long RECENT_DAYS = 2;

    private EarnedSeen() {
    }

    /**
     * A challenge's moment. Kept once set; set now when the challenge turns earned. A challenge found already earned
     * by the first import was earned before the application started to tell, and a row earned before this column
     * existed has no moment, so neither is news.
     */
    static Instant ofChallenge(Challenge existing, LocalDateTime earnedAt, boolean firstImport, Instant now) {
        if (existing != null && existing.getEarnedSeenAt() != null) {
            return existing.getEarnedSeenAt();
        }
        boolean newlyEarned = earnedAt != null && (existing == null ? !firstImport : existing.getEarnedAt() == null);
        return newlyEarned ? now : null;
    }

    /**
     * A badge's moment: set when it is earned again (a later date or a higher count) or for the first time, and kept
     * otherwise. A badge first listed already earned is news only when it was earned in the last days.
     */
    static Instant ofBadge(Badge existing, Badge read, Instant now, LocalDate today) {
        if (read.getEarnedDate() == null) {
            return existing == null ? null : existing.getEarnedSeenAt();
        }
        if (existing == null) {
            return read.getEarnedDate().isBefore(today.minusDays(RECENT_DAYS)) ? null : now;
        }
        return earnedAgain(existing, read) ? now : existing.getEarnedSeenAt();
    }

    private static boolean earnedAgain(Badge existing, Badge read) {
        return existing.getEarnedDate() == null
            || read.getEarnedDate().isAfter(existing.getEarnedDate())
            || read.getEarnedNumber() > existing.getEarnedNumber();
    }
}
