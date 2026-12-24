package timesheet.auth;

/** Angemeldet, aber keine Berechtigung für diese Aktion (HTTP 403). Prüfungen: siehe {@link Access}. */
public class ForbiddenException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ForbiddenException(String message) {
        super(message);
    }
}
