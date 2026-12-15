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
import timesheet.auth.Role;
import timesheet.auth.User;
import timesheet.db.DataAccessException;
import timesheet.db.Database;

/** Datenbankzugriff für Benutzerkonten und Anmelde-Tokens. */
public class UserDao {

    private static final DateTimeFormatter DB_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final Database db;

    public UserDao(Database db) {
        this.db = db;
    }

    /** Benutzer zusammen mit dem Passwort-Hash (nur für die Anmeldung). */
    public record UserWithHash(User user, String passwordHash) {
    }

    public User create(String email, String passwordHash, Role role, int employeeId) {
        String sql = "INSERT INTO users (email, password_hash, role, employee_id, created_at) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, email);
            ps.setString(2, passwordHash);
            ps.setString(3, role.name());
            ps.setInt(4, employeeId);
            ps.setString(5, LocalDateTime.now().format(DB_FORMAT));
            ps.executeUpdate();
            return new User(DaoUtil.generatedId(ps), email, role, employeeId);
        } catch (SQLException ex) {
            throw new DataAccessException("Für diese E-Mail-Adresse gibt es bereits ein Konto", ex);
        }
    }

    public Optional<UserWithHash> findByEmail(String email) {
        String sql = "SELECT * FROM users WHERE email = ?";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new UserWithHash(map(rs), rs.getString("password_hash"))) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Benutzer konnte nicht gelesen werden", ex);
        }
    }

    public Optional<User> findById(int id) {
        return queryOne("SELECT * FROM users WHERE user_id = ?", id);
    }

    public Optional<User> findByEmployeeId(int employeeId) {
        return queryOne("SELECT * FROM users WHERE employee_id = ?", employeeId);
    }

    public List<User> findAll() {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM users ORDER BY email");
             ResultSet rs = ps.executeQuery()) {
            List<User> result = new ArrayList<>();
            while (rs.next()) {
                result.add(map(rs));
            }
            return result;
        } catch (SQLException ex) {
            throw new DataAccessException("Benutzer konnten nicht gelesen werden", ex);
        }
    }

    public int countAdmins() {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM users WHERE role = 'ADMIN'");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException ex) {
            throw new DataAccessException("Admins konnten nicht gezählt werden", ex);
        }
    }

    public boolean updateRole(int userId, Role role) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("UPDATE users SET role = ? WHERE user_id = ?")) {
            ps.setString(1, role.name());
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new DataAccessException("Rolle konnte nicht geändert werden", ex);
        }
    }

    public boolean updatePassword(int userId, String passwordHash) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("UPDATE users SET password_hash = ? WHERE user_id = ?")) {
            ps.setString(1, passwordHash);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new DataAccessException("Passwort konnte nicht geändert werden", ex);
        }
    }

    /** Löscht ein Konto (der Mitarbeiter-Eintrag und seine Buchungen bleiben erhalten). */
    public boolean delete(int userId) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
            ps.setInt(1, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new DataAccessException("Konto konnte nicht gelöscht werden", ex);
        }
    }

    // ---------- Tokens ----------

    public void saveToken(String tokenHash, int userId, LocalDateTime expiresAt) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO auth_tokens (token_hash, user_id, expires_at) VALUES (?, ?, ?)")) {
            ps.setString(1, tokenHash);
            ps.setInt(2, userId);
            ps.setString(3, expiresAt.format(DB_FORMAT));
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new DataAccessException("Anmeldung konnte nicht gespeichert werden", ex);
        }
    }

    /** Benutzer zu einem gültigen (nicht abgelaufenen) Token. */
    public Optional<User> findByToken(String tokenHash, LocalDateTime now) {
        return queryOne("SELECT u.* FROM auth_tokens t JOIN users u ON u.user_id = t.user_id "
                + "WHERE t.token_hash = ? AND t.expires_at > ?", tokenHash, now.format(DB_FORMAT));
    }

    public void deleteToken(String tokenHash) {
        execute("DELETE FROM auth_tokens WHERE token_hash = ?", tokenHash);
    }

    public void deleteTokensOfUser(int userId) {
        execute("DELETE FROM auth_tokens WHERE user_id = ?", userId);
    }

    public void deleteExpiredTokens(LocalDateTime now) {
        execute("DELETE FROM auth_tokens WHERE expires_at <= ?", now.format(DB_FORMAT));
    }

    // ---------- Hilfsmethoden ----------

    private Optional<User> queryOne(String sql, Object... params) {
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Benutzer konnte nicht gelesen werden", ex);
        }
    }

    private void execute(String sql, Object param) {
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, param);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new DataAccessException("Datenbankfehler bei der Anmeldung", ex);
        }
    }

    private static User map(ResultSet rs) throws SQLException {
        return new User(rs.getInt("user_id"), rs.getString("email"), Role.valueOf(rs.getString("role")),
                rs.getInt("employee_id"));
    }
}
