package timesheet.dao;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import timesheet.auth.Role;
import timesheet.auth.User;

/** Datenbankzugriff für Benutzerkonten und Anmelde-Tokens. */
@Repository
public class UserDao {

    private static final DateTimeFormatter DB_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private static final RowMapper<User> MAPPER = (rs, row) -> new User(rs.getInt("user_id"), rs.getString("email"),
            Role.valueOf(rs.getString("role")), rs.getInt("employee_id"));

    private final JdbcTemplate jdbc;

    public UserDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Benutzer zusammen mit dem Passwort-Hash (nur für die Anmeldung). */
    public record UserWithHash(User user, String passwordHash) {
    }

    public User create(String email, String passwordHash, Role role, int employeeId) {
        try {
            int id = Inserts.insert(jdbc,
                    "INSERT INTO users (email, password_hash, role, employee_id, created_at) VALUES (?, ?, ?, ?, ?)",
                    email, passwordHash, role.name(), employeeId, LocalDateTime.now().format(DB_FORMAT));
            return new User(id, email, role, employeeId);
        } catch (DataAccessException ex) {
            throw new ConflictException("Für diese E-Mail-Adresse gibt es bereits ein Konto", ex);
        }
    }

    public Optional<UserWithHash> findByEmail(String email) {
        return jdbc.query("SELECT * FROM users WHERE email = ?",
                (rs, row) -> new UserWithHash(MAPPER.mapRow(rs, row), rs.getString("password_hash")), email)
                .stream().findFirst();
    }

    public Optional<User> findById(int id) {
        return jdbc.query("SELECT * FROM users WHERE user_id = ?", MAPPER, id).stream().findFirst();
    }

    public Optional<User> findByEmployeeId(int employeeId) {
        return jdbc.query("SELECT * FROM users WHERE employee_id = ?", MAPPER, employeeId).stream().findFirst();
    }

    public List<User> findAll() {
        return jdbc.query("SELECT * FROM users ORDER BY email", MAPPER);
    }

    public int countAdmins() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE role = 'ADMIN'", Integer.class);
    }

    public boolean updateRole(int userId, Role role) {
        return jdbc.update("UPDATE users SET role = ? WHERE user_id = ?", role.name(), userId) == 1;
    }

    public boolean updatePassword(int userId, String passwordHash) {
        return jdbc.update("UPDATE users SET password_hash = ? WHERE user_id = ?", passwordHash, userId) == 1;
    }

    /** Löscht ein Konto (der Mitarbeiter-Eintrag und seine Buchungen bleiben erhalten). */
    public boolean delete(int userId) {
        return jdbc.update("DELETE FROM users WHERE user_id = ?", userId) == 1;
    }

    // ---------- Tokens ----------

    public void saveToken(String tokenHash, int userId, LocalDateTime expiresAt) {
        jdbc.update("INSERT INTO auth_tokens (token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                tokenHash, userId, expiresAt.format(DB_FORMAT));
    }

    /** Benutzer zu einem gültigen (nicht abgelaufenen) Token. */
    public Optional<User> findByToken(String tokenHash, LocalDateTime now) {
        return jdbc.query("SELECT u.* FROM auth_tokens t JOIN users u ON u.user_id = t.user_id "
                + "WHERE t.token_hash = ? AND t.expires_at > ?", MAPPER, tokenHash, now.format(DB_FORMAT))
                .stream().findFirst();
    }

    public void deleteToken(String tokenHash) {
        jdbc.update("DELETE FROM auth_tokens WHERE token_hash = ?", tokenHash);
    }

    /** Meldet alle anderen Sitzungen eines Kontos ab, die mit {@code keepTokenHash} bleibt bestehen. */
    public void deleteOtherTokens(int userId, String keepTokenHash) {
        jdbc.update("DELETE FROM auth_tokens WHERE user_id = ? AND token_hash <> ?", userId,
                keepTokenHash == null ? "" : keepTokenHash);
    }

    public void deleteExpiredTokens(LocalDateTime now) {
        jdbc.update("DELETE FROM auth_tokens WHERE expires_at <= ?", now.format(DB_FORMAT));
    }
}
