package timesheet.auth;

/** Angemeldet, aber keine Berechtigung für diese Aktion (HTTP 403). */
public class ForbiddenException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ForbiddenException(String message) {
        super(message);
    }

    /** Wirft eine Exception, wenn der Benutzer kein Admin ist. */
    public static void requireAdmin(timesheet.auth.User user) {
        if (!user.isAdmin()) {
            throw new ForbiddenException("Dafür sind Admin-Rechte nötig");
        }
    }
}
