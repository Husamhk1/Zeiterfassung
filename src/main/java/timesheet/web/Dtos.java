package timesheet.web;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import timesheet.model.Employee;
import timesheet.model.Project;
import timesheet.model.TimeRecord;

/**
 * Datenobjekte für die REST-API (JSON). Getrennt von den Modellklassen, damit das
 * JSON-Format einfach bleibt (Datum "2026-12-15", Uhrzeit "08:00").
 */
public final class Dtos {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private Dtos() {
    }

    public record EmployeeDto(Integer id, String firstName, String lastName, String email, String position) {

        public static EmployeeDto from(Employee e) {
            return new EmployeeDto(e.getId(), e.getFirstName(), e.getLastName(), e.getEmail(), e.getPosition());
        }

        public Employee toModel() {
            return new Employee(firstName, lastName, email, blankToNull(position));
        }
    }

    /**
     * Projekt. {@code memberIds}: zugeordnete Mitarbeiter (nur für Admins, leer = für alle offen).
     * {@code bookable}: darf der angemeldete Benutzer auf das Projekt buchen?
     */
    public record ProjectDto(Integer id, String projectNumber, String projectName, String kundeName, String description,
                             List<Integer> memberIds, Boolean bookable) {

        public static ProjectDto from(Project p) {
            return new ProjectDto(p.getId(), p.getProjectNumber(), p.getProjectName(), p.getKundeName(), p.getDescription(), null, true);
        }

        public static ProjectDto from(Project p, List<Integer> memberIds, boolean bookable) {
            return new ProjectDto(p.getId(), p.getProjectNumber(), p.getProjectName(), p.getKundeName(), p.getDescription(),
                    memberIds, bookable);
        }

        public Project toModel() {
            // Beim Anlegen und Ändern ist der Kunde Pflicht
            return new Project(projectNumber, projectName, requireKunde(kundeName), blankToNull(description));
        }
    }

    /**
     * Zeitbuchung. Liegt {@code endTime} vor {@code startTime}, endet die Buchung am Folgetag
     * ({@code endsNextDay = true}). {@code workMinutes} wird nur ausgegeben, nicht gelesen.
     */
    public record TimeRecordDto(Integer id, Integer employeeId, Integer projectId, String date,
                                String startTime, String endTime, Integer breakMinutes, String comment,
                                Boolean endsNextDay, Long workMinutes) {

        public static TimeRecordDto from(TimeRecord t) {
            boolean nextDay = !t.getEnd().toLocalDate().equals(t.getStart().toLocalDate());
            return new TimeRecordDto(t.getId(), t.getEmployeeId(), t.getProjectId(),
                    t.getStart().toLocalDate().toString(),
                    t.getStart().format(HH_MM), t.getEnd().format(HH_MM),
                    (int) t.getBreakTime().toMinutes(), t.getComment(), nextDay,
                    t.getWorkDuration().toMinutes());
        }

        public TimeRecord toModel() {
            if (employeeId == null) {
                throw new IllegalArgumentException("Bitte einen Mitarbeiter auswählen");
            }
            if (projectId == null) {
                throw new IllegalArgumentException("Bitte ein Projekt auswählen");
            }
            return TimeRecord.of(employeeId, projectId, parseDate(date), startTime, endTime,
                    breakMinutes == null ? 0 : breakMinutes, blankToNull(comment));
        }
    }

    public record ErrorDto(String message) {
    }

    /** Neue Zuordnung eines Projekts; leere Liste = Projekt für alle offen. */
    public record MembersRequest(List<Integer> employeeIds) {
    }

    static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Datum fehlt");
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Ungültiges Datum: '" + value + "' (erwartet: JJJJ-MM-TT)", e);
        }
    }

    static String requireKunde(String kundeName) {
        if (kundeName == null || kundeName.isBlank()) {
            throw new IllegalArgumentException("Kunde darf nicht leer sein");
        }
        return kundeName.trim();
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
