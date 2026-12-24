package timesheet.dao;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import timesheet.model.TimeRecord;

/**
 * Datenbankzugriff für Zeitbuchungen – nur SQL.
 * Die Regeln (Projekt/Mitarbeiter vorhanden, keine Überschneidung) prüft {@code TimeRecordService}.
 */
@Repository
public class TimeRecordDao {

    /** Festes Format, damit Zeitpunkte in SQL korrekt verglichen und sortiert werden. */
    private static final DateTimeFormatter DB_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private static final RowMapper<TimeRecord> MAPPER = (rs, row) -> new TimeRecord(
            rs.getInt("time_record_id"),
            rs.getInt("employee_id"),
            rs.getInt("project_id"),
            LocalDateTime.parse(rs.getString("start_time"), DB_FORMAT),
            LocalDateTime.parse(rs.getString("end_time"), DB_FORMAT),
            Duration.ofMinutes(rs.getLong("break_minutes")),
            rs.getString("comment"));

    private final JdbcTemplate jdbc;

    public TimeRecordDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public TimeRecord insert(TimeRecord t) {
        t.setId(Inserts.insert(jdbc,
                "INSERT INTO time_records (employee_id, project_id, start_time, end_time, break_minutes, comment) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                t.getEmployeeId(), t.getProjectId(), t.getStart().format(DB_FORMAT), t.getEnd().format(DB_FORMAT),
                t.getBreakTime().toMinutes(), t.getComment()));
        return t;
    }

    /** Gibt {@code false} zurück, wenn es die ID nicht gibt. */
    public boolean update(int id, TimeRecord t) {
        boolean found = jdbc.update("UPDATE time_records SET employee_id = ?, project_id = ?, start_time = ?, "
                        + "end_time = ?, break_minutes = ?, comment = ? WHERE time_record_id = ?",
                t.getEmployeeId(), t.getProjectId(), t.getStart().format(DB_FORMAT), t.getEnd().format(DB_FORMAT),
                t.getBreakTime().toMinutes(), t.getComment(), id) == 1;
        if (found) {
            t.setId(id);
        }
        return found;
    }

    public boolean delete(int id) {
        return jdbc.update("DELETE FROM time_records WHERE time_record_id = ?", id) == 1;
    }

    public Optional<TimeRecord> findById(int id) {
        return jdbc.query("SELECT * FROM time_records WHERE time_record_id = ?", MAPPER, id).stream().findFirst();
    }

    /**
     * Flexible Suche: jeder Filter ist optional ({@code null} bzw. leer = ohne Einschränkung).
     * {@code kunde}: nur Buchungen auf Projekte mit genau diesem Kunden.
     * {@code from}/{@code to} beziehen sich auf den Starttag und sind inklusive.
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
        return jdbc.query(sql.toString(), MAPPER, params.toArray());
    }

    /**
     * Eine Buchung desselben Mitarbeiters, die sich zeitlich mit [start, end) überschneidet und für die
     * kein paralleles Arbeiten erlaubt ist. Direkt anschließende Buchungen (Ende 11:30, Beginn 11:30) sind erlaubt.
     *
     * <p>Parallel arbeiten darf man nur für <em>verschiedene</em> Kunden. Hat eines der beiden Projekte
     * keinen Kunden, gilt es als gleicher Kunde (dann ist unklar, für wen gearbeitet wurde).
     *
     * @param excludeId beim Ändern die eigene Buchung, die nicht mitzählt (sonst {@code null})
     */
    public Optional<TimeRecord> findConflicting(int employeeId, int projectId, LocalDateTime start, LocalDateTime end,
                                                Integer excludeId) {
        String sql = "SELECT t.* FROM time_records t JOIN projects p ON p.project_id = t.project_id "
                + "WHERE t.employee_id = ? AND t.start_time < ? AND t.end_time > ? "
                + "AND (p.kunde_name IS NULL "
                + "     OR (SELECT kunde_name FROM projects WHERE project_id = ?) IS NULL "
                + "     OR p.kunde_name = (SELECT kunde_name FROM projects WHERE project_id = ?)) "
                + "AND t.time_record_id <> ? ORDER BY t.start_time LIMIT 1";
        return jdbc.query(sql, MAPPER, employeeId, end.format(DB_FORMAT), start.format(DB_FORMAT),
                projectId, projectId, excludeId == null ? -1 : excludeId).stream().findFirst();
    }
}
