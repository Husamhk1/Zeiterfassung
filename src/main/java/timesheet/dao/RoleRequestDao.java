package timesheet.dao;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Datenbankzugriff für Anfragen nach Admin-Rechten (Tabelle {@code role_requests}). */
@Repository
public class RoleRequestDao {

    private static final DateTimeFormatter DB_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    public enum Status { PENDING, APPROVED, REJECTED, WITHDRAWN }

    /** Eine Anfrage inkl. Name und E-Mail der anfragenden Person (für die Anzeige beim Admin). */
    public record RoleRequest(int id, int userId, String email, String firstName, String lastName,
                              String reason, Status status, LocalDateTime createdAt, LocalDateTime decidedAt) {
    }

    private static final String SELECT = "SELECT r.*, u.email, e.first_name, e.last_name FROM role_requests r "
            + "JOIN users u ON u.user_id = r.user_id JOIN employees e ON e.employee_id = u.employee_id ";

    private static final RowMapper<RoleRequest> MAPPER = (rs, row) -> {
        String decided = rs.getString("decided_at");
        return new RoleRequest(rs.getInt("request_id"), rs.getInt("user_id"), rs.getString("email"),
                rs.getString("first_name"), rs.getString("last_name"), rs.getString("reason"),
                Status.valueOf(rs.getString("status")),
                LocalDateTime.parse(rs.getString("created_at"), DB_FORMAT),
                decided == null ? null : LocalDateTime.parse(decided, DB_FORMAT));
    };

    private final JdbcTemplate jdbc;

    public RoleRequestDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Legt eine offene Anfrage an. Gibt es schon eine offene, lehnt die Datenbank das ab. */
    public RoleRequest create(int userId, String reason) {
        try {
            int id = Inserts.insert(jdbc,
                    "INSERT INTO role_requests (user_id, reason, status, created_at) VALUES (?, ?, 'PENDING', ?)",
                    userId, reason, LocalDateTime.now().format(DB_FORMAT));
            return findById(id).orElseThrow();
        } catch (DataAccessException ex) {
            throw new ConflictException("Es gibt bereits eine offene Anfrage", ex);
        }
    }

    public Optional<RoleRequest> findById(int id) {
        return jdbc.query(SELECT + "WHERE r.request_id = ?", MAPPER, id).stream().findFirst();
    }

    /** Neueste Anfrage eines Benutzers (egal welcher Status), z. B. für „Mein Konto“. */
    public Optional<RoleRequest> findLatestByUser(int userId) {
        return jdbc.query(SELECT + "WHERE r.user_id = ? ORDER BY r.request_id DESC LIMIT 1", MAPPER, userId)
                .stream().findFirst();
    }

    /** Alle offenen Anfragen, älteste zuerst. */
    public List<RoleRequest> findPending() {
        return jdbc.query(SELECT + "WHERE r.status = 'PENDING' ORDER BY r.created_at, r.request_id", MAPPER);
    }

    /**
     * Setzt den Status einer offenen Anfrage. Gibt {@code false} zurück, wenn sie nicht (mehr) offen ist –
     * so kann eine Anfrage nicht zweimal entschieden werden.
     */
    public boolean decide(int requestId, Status status, Integer decidedBy) {
        return jdbc.update("UPDATE role_requests SET status = ?, decided_at = ?, decided_by = ? "
                        + "WHERE request_id = ? AND status = 'PENDING'",
                status.name(), LocalDateTime.now().format(DB_FORMAT), decidedBy, requestId) == 1;
    }
}
