package timesheet.model;

/** Eine Zeitbuchung überschneidet sich mit einer anderen Buchung desselben Mitarbeiters (HTTP 409). */
public class OverlapException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public OverlapException(String message) {
        super(message);
    }
}
