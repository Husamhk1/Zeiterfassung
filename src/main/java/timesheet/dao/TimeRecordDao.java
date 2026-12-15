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
        if (!employees.exists(t.getEmployeeId())) {
            throw new DataAccessException("Mitarbeiter " + t.getEmployeeId() + " existiert nicht");
        }
        if (!projects.exists(t.getProjectId())) {
            throw new DataAccessException("Projekt " + t.getProjectId() + " existiert nicht");
        }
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
        return query("SELECT * FROM time_records WHERE employee_id = ? AND start_time >= ? AND start_time < ? "
                        + "ORDER BY start_time",
                employeeId, from.atStartOfDay().format(DB_FORMAT), to.plusDays(1).atStartOfDay().format(DB_FORMAT));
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
