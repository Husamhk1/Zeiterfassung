package timesheet.db;

/**
 * Wird geworfen, wenn ein Datenbankzugriff fehlschlägt.
 * Ungeprüfte Exception, damit Fehler nicht stillschweigend verschluckt werden.
 */
public class DataAccessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DataAccessException(String message) {
        super(message);
    }

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
