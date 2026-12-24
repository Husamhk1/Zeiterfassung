package timesheet.model;

/** Gemeinsame Prüfungen für Eingaben. Fehler ergeben in der API HTTP 400. */
public final class Validation {

    private Validation() {
    }

    /** Text darf nicht leer sein; gibt ihn ohne Leerzeichen am Rand zurück. */
    public static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " darf nicht leer sein");
        }
        return value.trim();
    }

    /** Leerer Text wird zu {@code null}, sonst ohne Leerzeichen am Rand. */
    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
