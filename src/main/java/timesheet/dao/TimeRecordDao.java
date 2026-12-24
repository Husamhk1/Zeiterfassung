package timesheet.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import timesheet.db.DataAccessException;
import timesheet.db.Database;
import timesheet.model.OverlapException;
import timesheet.model.TimeRecord;

/** Datenbankzugriff für Zeitbuchungen. */
public class TimeRecordDao {

    /** Festes Format, damit Zeitpunkte in SQL korrekt verglichen und sortiert werden. */
    private static final DateTimeFormatter DB_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final Database db;
    private final EmployeeDao employees;
    private final ProjectDao projects;

    public TimeRecordDao(Database db) {
        this.db = db;
        this.employees = new EmployeeDao(db);
        this.projects = new ProjectDao(db);
    }

    /**
     * Speichert eine Zeitbuchung. Mitarbeiter und Projekt müssen existieren,
     * sonst gibt es eine verständliche Fehlermeldung.
     */
    public TimeRecord create(TimeRecord t) {
        checkReferences(t);
        checkOverlap(t, null);
        // Spaltenreihenfolge und Parameter-Indizes passen jetzt zusammen
        String sql = "INSERT INTO time_records (employee_id, project_id, start_time, end_time, break_minutes, comment) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, t.getEmployeeId());
            ps.setInt(2, t.getProjectId());
            ps.setString(3, t.getStart().format(DB_FORMAT));
            ps.setString(4, t.getEnd().format(DB_FORMAT));
            ps.setLong(5, t.getBreakTime().toMinutes());
            ps.setString(6, t.getComment());
            ps.executeUpdate();
            t.setId(DaoUtil.generatedId(ps));
            return t;
        } catch (SQLException ex) {
            throw new DataAccessException("Zeitbuchung konnte nicht gespeichert werden", ex);
        }
    }

    /** Ändert eine Zeitbuchung. Gibt {@code false} zurück, wenn es die ID nicht gibt. */
    public boolean update(int id, TimeRecord t) {
        checkReferences(t);
        checkOverlap(t, id);
        String sql = "UPDATE time_records SET employee_id = ?, project_id = ?, start_time = ?, end_time = ?, "
                + "break_minutes = ?, comment = ? WHERE time_record_id = ?";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, t.getEmployeeId());
            ps.setInt(2, t.getProjectId());
            ps.setString(3, t.getStart().format(DB_FORMAT));
            ps.setString(4, t.getEnd().format(DB_FORMAT));
            ps.setLong(5, t.getBreakTime().toMinutes());
            ps.setString(6, t.getComment());
            ps.setInt(7, id);
            boolean found = ps.executeUpdate() == 1;
            if (found) {
                t.setId(id);
            }
            return found;
        } catch (SQLException ex) {
            throw new DataAccessException("Zeitbuchung konnte nicht geändert werden", ex);
        }
    }

    public boolean delete(int id) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM time_records WHERE time_record_id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new DataAccessException("Zeitbuchung " + id + " konnte nicht gelöscht werden", ex);
        }
    }

    /**
     * Flexible Suche: jeder Filter ist optional ({@code null} = ohne Einschränkung).
     * {@code from}/{@code to} beziehen sich auf den Starttag und sind inklusive.
     */
    public List<TimeRecord> find(Integer employeeId, Integer projectId, LocalDate from, LocalDate to) {
        return find(employeeId, projectId, null, from, to);
    }

    /**
     * Wie oben, zusätzlich nach Kunde: nur Buchungen auf Projekte mit genau diesem {@code kunde_name}.
     * {@code kunde = null} oder leer = alle Kunden.
     */
    public List<TimeRecord> find(Integer employeeId, Integer projectId, String kunde, LocalDate from, LocalDate to) {
        StringBuilder sql = new StringBuilder("SELECT * FROM time_records WHERE 1 = 1");
        List<Object> params = new ArrayList<>();
        if (employeeId != null) {
            sql.append(" AND employee_id = ?");
            params.add(employeeId);
        }
        if (projectId != null) {
            sql.append(" AND project_id = ?");
            params.add(projectId);
        }
        if (kunde != null && !kunde.isBlank()) {
            sql.append(" AND project_id IN (SELECT project_id FROM projects WHERE kunde_name = ?)");
            params.add(kunde.trim());
        }
        if (from != null) {
            sql.append(" AND start_time >= ?");
            params.add(from.atStartOfDay().format(DB_FORMAT));
        }
        if (to != null) {
            sql.append(" AND start_time < ?");
            params.add(to.plusDays(1).atStartOfDay().format(DB_FORMAT));
        }
        sql.append(" ORDER BY start_time, time_record_id");
        return query(sql.toString(), params.toArray());
    }

    /**
     * Sucht eine Buchung desselben Mitarbeiters, die sich zeitlich mit [start, end) überschneidet.
     * Direkt aneinander anschließende Buchungen (Ende 11:30, nächster Beginn 11:30) sind erlaubt.
     *
     * @param excludeId beim Ändern die eigene Buchung, die nicht mitzählt (sonst {@code null})
     */
    public Optional<TimeRecord> findOverlapping(int employeeId, int projectId, LocalDateTime start, LocalDateTime end,
                                                Integer excludeId) {
        // Für verschiedene Kunden darf parallel gearbeitet werden (z. B. Migration für Kunde A läuft,
        // währenddessen Arbeit für Kunde B). Gesperrt bleibt eine Überschneidung, wenn beide Projekte
        // denselben Kunden haben – oder eines der beiden noch keinen Kunden hat (dann ist es unklar).
        String sql = "SELECT t.* FROM time_records t JOIN projects p ON p.project_id = t.project_id "
                + "WHERE t.employee_id = ? AND t.start_time < ? AND t.end_time > ? "
                + "AND (p.kunde_name IS NULL "
                + "     OR (SELECT kunde_name FROM projects WHERE project_id = ?) IS NULL "
                + "     OR p.kunde_name = (SELECT kunde_name FROM projects WHERE project_id = ?))"
                + (excludeId == null ? "" : " AND t.time_record_id <> ?") + " ORDER BY t.start_time LIMIT 1";
        List<Object> params = new ArrayList<>(List.of(employeeId, end.format(DB_FORMAT), start.format(DB_FORMAT),
                projectId, projectId));
        if (excludeId != null) {
            params.add(excludeId);
        }
        return query(sql, params.toArray()).stream().findFirst();
    }

    private static final DateTimeFormatter DATE_DE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME_DE = DateTimeFormatter.ofPattern("HH:mm");

    private void checkOverlap(TimeRecord t, Integer excludeId) {
        findOverlapping(t.getEmployeeId(), t.getProjectId(), t.getStart(), t.getEnd(), excludeId).ifPresent(o -> {
            String project = projects.findById(o.getProjectId())
                    .map(p -> " (" + p.getProjectNumber() + " – " + p.getProjectName()
                            + (p.getKundeName() == null ? ", ohne Kunde" : ", gleicher Kunde " + p.getKundeName()) + ")")
                    .orElse("");
            boolean nextDay = !o.getEnd().toLocalDate().equals(o.getStart().toLocalDate());
            throw new OverlapException("Überschneidet sich mit der Buchung am " + o.getStart().format(DATE_DE)
                    + " von " + o.getStart().format(TIME_DE) + " bis " + o.getEnd().format(TIME_DE)
                    + (nextDay ? " (Folgetag)" : "") + project);
        });
    }

    private void checkReferences(TimeRecord t) {
        if (!employees.exists(t.getEmployeeId())) {
            throw new IllegalArgumentException("Mitarbeiter " + t.getEmployeeId() + " existiert nicht");
        }
        if (!projects.exists(t.getProjectId())) {
            throw new IllegalArgumentException("Projekt " + t.getProjectId() + " existiert nicht");
        }
    }

    public Optional<TimeRecord> findById(int id) {
        List<TimeRecord> list = query("SELECT * FROM time_records WHERE time_record_id = ?", id);
        return list.stream().findFirst();
    }

    public List<TimeRecord> findAll() {
        return query("SELECT * FROM time_records ORDER BY start_time");
    }

    public List<TimeRecord> findByEmployee(int employeeId) {
        return query("SELECT * FROM time_records WHERE employee_id = ? ORDER BY start_time", employeeId);
    }

    /** Buchungen eines Mitarbeiters, die im Zeitraum [from, to] (jeweils inklusive) beginnen. */
    public List<TimeRecord> findByEmployeeBetween(int employeeId, LocalDate from, LocalDate to) {
        return find(employeeId, null, from, to);
    }

    /** Summe der Netto-Arbeitszeit eines Mitarbeiters im Zeitraum. */
    public Duration totalWorkTime(int employeeId, LocalDate from, LocalDate to) {
        return findByEmployeeBetween(employeeId, from, to).stream()
                .map(TimeRecord::getWorkDuration)
                .reduce(Duration.ZERO, Duration::plus);
    }

    private List<TimeRecord> query(String sql, Object... params) {
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<TimeRecord> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(map(rs));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Zeitbuchungen konnten nicht gelesen werden", ex);
        }
    }

    private static TimeRecord map(ResultSet rs) throws SQLException {
        return new TimeRecord(
                rs.getInt("time_record_id"),
                rs.getInt("employee_id"),
                rs.getInt("project_id"),
                LocalDateTime.parse(rs.getString("start_time"), DB_FORMAT),
                LocalDateTime.parse(rs.getString("end_time"), DB_FORMAT),
                Duration.ofMinutes(rs.getLong("break_minutes")),
                rs.getString("comment"));
    }
}
