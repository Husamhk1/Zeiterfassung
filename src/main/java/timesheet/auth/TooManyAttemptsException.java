package timesheet.auth;

/** Zu viele Fehlversuche, z. B. beim Admin-Code (HTTP 429). */
public class TooManyAttemptsException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TooManyAttemptsException(String message) {
        super(message);
    }
}
