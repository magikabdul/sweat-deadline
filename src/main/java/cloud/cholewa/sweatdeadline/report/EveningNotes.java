package cloud.cholewa.sweatdeadline.report;

/** Fixed sentences of the evening e-mail, shared by both bodies. */
final class EveningNotes {

    static final String QUIET = "Dziś bez odznak i bez postępu.";

    private EveningNotes() {
    }

    /** The time of the figures and where the final result of the day is. */
    static String closing(String time) {
        return ("Stan na %s – liczy się to, co zegarek zdążył zsynchronizować z Garminem. "
            + "Końcowy wynik dnia jest w aplikacji („Dziś i wczoraj”).").formatted(time);
    }
}
