package cloud.cholewa.sweatdeadline.report;

/**
 * Why a report was not sent. Only this code is stored: mail error messages may hold addresses.
 */
public enum ReportError {
    /** No SMTP host, sender or recipient. */
    NOT_CONFIGURED,
    /** The mail server refused the login. */
    AUTHENTICATION,
    /** The message could not be handed to the mail server. */
    SEND_FAILED,
    /** The report could not be put together. */
    COMPOSE_FAILED,
    /** The application stopped while sending; whether the e-mail left is unknown. */
    INTERRUPTED
}
