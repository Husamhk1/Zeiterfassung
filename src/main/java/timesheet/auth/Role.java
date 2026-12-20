package timesheet.auth;

public enum Role {
    /** Zugriff auf alle Daten, verwaltet Mitarbeiter, Projekte und Benutzer. */
    ADMIN,
    /** Sieht und bearbeitet nur die eigenen Buchungen. */
    EMPLOYEE
}
