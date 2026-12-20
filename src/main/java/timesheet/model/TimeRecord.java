package timesheet.model;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Objects;

/**
 * Eine Zeitbuchung eines Mitarbeiters auf ein Projekt.
 *
 * <p>Start und Ende enthalten jetzt Datum <em>und</em> Uhrzeit. Dadurch funktionieren
 * auch Schichten über Mitternacht, und man weiß, an welchem Tag gearbeitet wurde.
 * Die Arbeitszeit wird immer aus Start, Ende und Pause berechnet und nicht separat
 * gespeichert, damit sie nie zu den anderen Werten im Widerspruch steht.
 */
public class TimeRecord {

    /** 24-Stunden-Format, z. B. "8:0", "17:00", "7:05:30". */
    private static final DateTimeFormatter TIME_24H = DateTimeFormatter.ofPattern("H:m[:s]");

    /** 12-Stunden-Format mit AM/PM, z. B. "9:30 PM" (braucht "h" statt "H"). */
    private static final DateTimeFormatter TIME_12H = new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("h:m[:s] a")
            .toFormatter(Locale.ENGLISH);

    private Integer id;
    private final int employeeId;
    private final int projectId;
    private final LocalDateTime start;
    private final LocalDateTime end;
    private final Duration breakTime;
    private final String comment;

    public TimeRecord(int employeeId, int projectId, LocalDateTime start, LocalDateTime end,
                      Duration breakTime, String comment) {
        this(null, employeeId, projectId, start, end, breakTime, comment);
    }

    public TimeRecord(Integer id, int employeeId, int projectId, LocalDateTime start, LocalDateTime end,
                      Duration breakTime, String comment) {
        this.id = id;
        this.employeeId = employeeId;
        this.projectId = projectId;
        this.start = Objects.requireNonNull(start, "Start darf nicht leer sein");
        this.end = Objects.requireNonNull(end, "Ende darf nicht leer sein");
        this.breakTime = breakTime == null ? Duration.ZERO : breakTime;
        this.comment = comment;

        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("Ende (" + end + ") muss nach dem Start (" + start + ") liegen");
        }
        if (this.breakTime.isNegative()) {
            throw new IllegalArgumentException("Pause darf nicht negativ sein");
        }
        if (this.breakTime.compareTo(Duration.between(start, end)) >= 0) {
            throw new IllegalArgumentException("Pause ist länger als die Anwesenheit");
        }
    }

    /**
     * Bequeme Variante für Eingaben wie {@code "8:0"}, {@code "17:00"} oder {@code "9:30 PM"}.
     * Liegt das Ende vor dem Start, wird es als Folgetag interpretiert (Nachtschicht).
     */
    public static TimeRecord of(int employeeId, int projectId, LocalDate date, String startTime,
                                String endTime, int breakMinutes, String comment) {
        LocalDateTime start = LocalDateTime.of(date, parseTime(startTime));
        LocalDateTime end = LocalDateTime.of(date, parseTime(endTime));
        if (!end.isAfter(start)) {
            end = end.plusDays(1);
        }
        return new TimeRecord(employeeId, projectId, start, end, Duration.ofMinutes(breakMinutes), comment);
    }

    public static LocalTime parseTime(String time) {
        String value = Objects.requireNonNull(time, "Uhrzeit fehlt").trim();
        DateTimeFormatter format = value.matches("(?i).*\\s[ap]m$") ? TIME_12H : TIME_24H;
        try {
            return LocalTime.parse(value, format);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Ungültige Uhrzeit: '" + time + "'", e);
        }
    }

    /** Netto-Arbeitszeit = Ende − Start − Pause. */
    public Duration getWorkDuration() {
        return Duration.between(start, end).minus(breakTime);
    }

    /** Arbeitszeit in Stunden als Dezimalzahl, z. B. 7.5. */
    public double getWorkHours() {
        return getWorkDuration().toMinutes() / 60.0;
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public int getEmployeeId() { return employeeId; }
    public int getProjectId() { return projectId; }
    public LocalDateTime getStart() { return start; }
    public LocalDateTime getEnd() { return end; }
    public Duration getBreakTime() { return breakTime; }
    public String getComment() { return comment; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TimeRecord)) return false;
        TimeRecord t = (TimeRecord) o;
        return Objects.equals(id, t.id) && employeeId == t.employeeId && projectId == t.projectId
                && start.equals(t.start) && end.equals(t.end) && breakTime.equals(t.breakTime)
                && Objects.equals(comment, t.comment);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, employeeId, projectId, start, end, breakTime, comment);
    }

    @Override
    public String toString() {
        return String.format(Locale.GERMANY, "%s\tMA %d\tProj %d\t%s – %s\tPause %d min\t%.2f h\t%s",
                id, employeeId, projectId, start, end, breakTime.toMinutes(), getWorkHours(),
                comment == null ? "" : comment);
    }
}
