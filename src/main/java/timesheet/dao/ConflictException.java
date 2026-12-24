package timesheet.dao;

/**
 * Speichern widerspricht den Daten in der Datenbank (HTTP 409), z. B. doppelte E-Mail,
 * doppelte Projektnummer oder Löschen eines Mitarbeiters, der noch Buchungen hat.
 */
public class ConflictException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
