package timesheet.web;

/** Ein Datensatz mit dieser ID existiert nicht (HTTP 404). */
public class NotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public NotFoundException(String message) {
        super(message);
    }
}
