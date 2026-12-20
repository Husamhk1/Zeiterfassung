package timesheet.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import timesheet.db.DataAccessException;
import timesheet.db.Database;

/** Datenbankzugriff für Anfragen nach Admin-Rechten (Tabelle {@code role_requests}). */
public class RoleRequestDao {

    private static final DateTimeFormatter DB_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    public enum Status { PENDING, APPROVED, REJECTED, WITHDRAWN }

    /** Eine Anfrage inkl. Name und E-Mail der anfragenden Person (für die Anzeige beim Admin). */
    public record RoleRequest(int id, int userId, String email, String firstName, String lastName,
                              String reason, Status status, LocalDateTime createdAt, LocalDateTime decidedAt) {
    }

    private static final String SELECT = "SELECT r.*, u.email, e.first_name, e.last_name FROM role_requests r "
            + "JOIN users u ON u.user_id = r.user_id JOIN employees e ON e.employee_id = u.employee_id ";

    private final Database db;

    public RoleRequestDao(Database db) {
        this.db = db;
    }

    /** Legt eine offene Anfrage an. Gibt es schon eine offene, wird das abgelehnt. */
    public RoleRequest create(int userId, String reason) {
        String sql = "INSERT INTO role_requests (user_id, reason, status, created_at) VALUES (?, ?, 'PENDING', ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, userId);
            ps.setString(2, reason);
            ps.setString(3, LocalDateTime.now().format(DB_FORMAT));
            ps.executeUpdate();
            return findById(DaoUtil.generatedId(ps)).orElseThrow();
        } catch (SQLException ex) {
            throw new DataAccessException("Es gibt bereits eine offene Anfrage", ex);
        }
    }

    public Optional<RoleRequest> findById(int id) {
        List<RoleRequest> list = query(SELECT + "WHERE r.request_id = ?", id);
        return list.stream().findFirst();
    }

    /** Neueste Anfrage eines Benutzers (egal welcher Status), z. B. für „Mein Konto“. */
    public Optional<RoleRequest> findLatestByUser(int userId) {
        return query(SELECT + "WHERE r.user_id = ? ORDER BY r.request_id DESC LIMIT 1", userId).stream().findFirst();
    }

    /** Alle offenen Anfragen, älteste zuerst. */
    public List<RoleRequest> findPending() {
        return query(SELECT + "WHERE r.status = 'PENDING' ORDER BY r.created_at, r.request_id");
    }

    /**
     * Setzt den Status einer offenen Anfrage. Gibt {@code false} zurück, wenn sie nicht (mehr) offen ist –
     * so kann eine Anfrage nicht zweimal entschieden werden.
     */
    public boolean decide(int requestId, Status status, Integer decidedBy) {
        String sql = "UPDATE role_requests SET status = ?, decided_at = ?, decided_by = ? "
                + "WHERE request_id = ? AND status = 'PENDING'";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, LocalDateTime.now().format(DB_FORMAT));
            ps.setObject(3, decidedBy);
            ps.setInt(4, requestId);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new DataAccessException("Anfrage konnte nicht gespeichert werden", ex);
        }
    }

    private List<RoleRequest> query(String sql, Object... params) {
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<RoleRequest> result = new ArrayList<>();
                while (rs.next()) {
                    String decided = rs.getString("decided_at");
                    result.add(new RoleRequest(rs.getInt("request_id"), rs.getInt("user_id"), rs.getString("email"),
                            rs.getString("first_name"), rs.getString("last_name"), rs.getString("reason"),
                            Status.valueOf(rs.getString("status")),
                            LocalDateTime.parse(rs.getString("created_at"), DB_FORMAT),
                            decided == null ? null : LocalDateTime.parse(decided, DB_FORMAT)));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Anfragen konnten nicht gelesen werden", ex);
        }
    }
}
