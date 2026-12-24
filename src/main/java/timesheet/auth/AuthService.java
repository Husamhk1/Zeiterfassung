package timesheet.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import timesheet.dao.EmployeeDao;
import timesheet.dao.UserDao;
import timesheet.model.Employee;

/**
 * Registrierung, Anmeldung und Abmeldung.
 *
 * <ul>
 *   <li>Wer bei der Registrierung den richtigen Admin-Code angibt, wird Admin, alle anderen Mitarbeiter.</li>
 *   <li>Gibt es schon einen Mitarbeiter mit derselben E-Mail (vom Admin angelegt) und noch kein Konto dazu,
 *       wird das Konto mit ihm verknüpft – sonst wird ein neuer Mitarbeiter angelegt.</li>
 *   <li>Nach der Anmeldung bekommt der Browser ein zufälliges Token, das bei jeder Anfrage mitgeschickt wird.</li>
 * </ul>
 */
@Service
public class AuthService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AuthService.class);

    public static final int MIN_PASSWORD_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Nach so vielen falschen Admin-Codes wird ein Konto vorübergehend gesperrt. */
    public static final int MAX_CODE_ATTEMPTS = 5;
    public static final Duration CODE_LOCK_TIME = Duration.ofMinutes(15);

    /** Fehlversuche beim Admin-Code je Benutzer (nur im Arbeitsspeicher, nach Neustart zurückgesetzt). */
    private final Map<Integer, CodeAttempts> codeAttempts = new ConcurrentHashMap<>();

    private record CodeAttempts(int failures, LocalDateTime lockedUntil) {
    }

    private final UserDao users;
    private final EmployeeDao employees;
    private final String adminCode;
    private final Duration tokenLifetime;

    /**
     * Für Spring: Admin-Code aus {@code zeiterfassung.admin-code} (bzw. Umgebungsvariable
     * {@code ZEITERFASSUNG_ADMIN_CODE}), Gültigkeit der Anmeldung aus {@code zeiterfassung.login-hours}.
     */
    @Autowired
    public AuthService(UserDao users, EmployeeDao employees,
                       @Value("${zeiterfassung.admin-code:}") String adminCode,
                       @Value("${zeiterfassung.login-hours:12}") long loginHours) {
        this(users, employees, adminCode, Duration.ofHours(loginHours));
        if (this.adminCode.isEmpty()) {
            LOGGER.warn("Kein Admin-Code gesetzt (zeiterfassung.admin-code) – Admin-Registrierung ist abgeschaltet.");
        } else if (this.adminCode.length() < 8) {
            LOGGER.warn("Der Admin-Code ist kürzer als 8 Zeichen – bitte einen längeren, schwer zu erratenden Code wählen.");
        }
    }

    /**
     * @param adminCode geheimer Code für Admin-Konten; leer = Admin-Registrierung ist abgeschaltet
     */
    public AuthService(UserDao users, EmployeeDao employees, String adminCode, Duration tokenLifetime) {
        this.users = users;
        this.employees = employees;
        this.adminCode = adminCode == null ? "" : adminCode.trim();
        this.tokenLifetime = tokenLifetime;
    }

    /** Ergebnis einer Anmeldung: das Token (nur einmal sichtbar) und der Benutzer. */
    public record Session(String token, User user, LocalDateTime expiresAt) {
    }

    public User register(String firstName, String lastName, String email, String password, String givenAdminCode) {
        String normalizedEmail = normalizeEmail(email);
        validatePassword(password);

        Role role = Role.EMPLOYEE;
        if (givenAdminCode != null && !givenAdminCode.isBlank()) {
            if (adminCode.isEmpty()) {
                throw new IllegalArgumentException(
                        "Admin-Registrierung ist nicht eingerichtet (zeiterfassung.admin-code fehlt auf dem Server)");
            }
            if (!constantTimeEquals(givenAdminCode.trim(), adminCode)) {
                throw new IllegalArgumentException("Der Admin-Code ist falsch");
            }
            role = Role.ADMIN;
        }

        if (users.findByEmail(normalizedEmail).isPresent()) {
            throw new IllegalArgumentException("Für diese E-Mail-Adresse gibt es bereits ein Konto");
        }

        Optional<Employee> existing = employees.findByEmail(normalizedEmail);
        Employee employee;
        if (existing.isPresent()) {
            employee = existing.get();
            if (users.findByEmployeeId(employee.getId()).isPresent()) {
                throw new IllegalArgumentException("Für diesen Mitarbeiter gibt es bereits ein Konto");
            }
        } else {
            employee = employees.create(new Employee(firstName, lastName, normalizedEmail, null));
        }
        return users.create(normalizedEmail, PasswordHasher.hash(password), role, employee.getId());
    }

    public Session login(String email, String password) {
        Optional<UserDao.UserWithHash> found = users.findByEmail(normalizeEmailLenient(email));
        // Gleiche Meldung für "unbekannte E-Mail" und "falsches Passwort", damit man keine Konten erraten kann
        if (found.isEmpty() || !PasswordHasher.matches(password, found.get().passwordHash())) {
            throw new UnauthorizedException("E-Mail oder Passwort ist falsch");
        }
        LocalDateTime now = LocalDateTime.now();
        users.deleteExpiredTokens(now);
        String token = newToken();
        LocalDateTime expires = now.plus(tokenLifetime);
        users.saveToken(sha256(token), found.get().user().id(), expires);
        return new Session(token, found.get().user(), expires);
    }

    /**
     * Prüft den Admin-Code für eine Rollenänderung. Wird bei jeder Änderung verlangt –
     * auch von Admins. Nach {@value #MAX_CODE_ATTEMPTS} Fehlversuchen ist der Benutzer
     * für {@link #CODE_LOCK_TIME} gesperrt, damit niemand den Code durch Ausprobieren errät.
     */
    public void verifyAdminCode(User user, String givenCode) {
        if (adminCode.isEmpty()) {
            throw new IllegalArgumentException(
                    "Rollen ändern ist nicht eingerichtet (zeiterfassung.admin-code fehlt auf dem Server)");
        }
        LocalDateTime now = LocalDateTime.now();
        CodeAttempts attempts = codeAttempts.get(user.id());
        if (attempts != null && attempts.lockedUntil() != null && now.isBefore(attempts.lockedUntil())) {
            long minutes = Math.max(1, Duration.between(now, attempts.lockedUntil()).toMinutes() + 1);
            throw new TooManyAttemptsException("Zu viele falsche Admin-Codes. Bitte in " + minutes
                    + " Minuten erneut versuchen.");
        }
        if (givenCode == null || givenCode.isBlank()) {
            throw new IllegalArgumentException("Bitte den Admin-Code eingeben");
        }
        if (!constantTimeEquals(givenCode.trim(), adminCode)) {
            int failures = (attempts == null || attempts.lockedUntil() != null ? 0 : attempts.failures()) + 1;
            if (failures >= MAX_CODE_ATTEMPTS) {
                codeAttempts.put(user.id(), new CodeAttempts(failures, now.plus(CODE_LOCK_TIME)));
                throw new TooManyAttemptsException("Zu viele falsche Admin-Codes. Rollen ändern ist für "
                        + CODE_LOCK_TIME.toMinutes() + " Minuten gesperrt.");
            }
            codeAttempts.put(user.id(), new CodeAttempts(failures, null));
            int left = MAX_CODE_ATTEMPTS - failures;
            throw new IllegalArgumentException("Der Admin-Code ist falsch (noch " + left
                    + (left == 1 ? " Versuch)" : " Versuche)"));
        }
        codeAttempts.remove(user.id());
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            users.deleteToken(sha256(token));
        }
    }

    /** Prüft ein Token und liefert den zugehörigen Benutzer. */
    public Optional<User> authenticate(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return users.findByToken(sha256(token), LocalDateTime.now());
    }

    /**
     * Ändert das Passwort und meldet alle <em>anderen</em> Sitzungen dieses Kontos ab, z. B. ein
     * vergessenes Gerät oder jemanden, der das alte Passwort kannte. Die aktuelle Sitzung bleibt angemeldet.
     *
     * @param currentToken Token der Sitzung, aus der geändert wird (bleibt gültig)
     */
    public void changePassword(User user, String oldPassword, String newPassword, String currentToken) {
        UserDao.UserWithHash current = users.findByEmail(user.email())
                .orElseThrow(() -> new UnauthorizedException("Konto existiert nicht mehr"));
        if (!PasswordHasher.matches(oldPassword, current.passwordHash())) {
            throw new IllegalArgumentException("Das bisherige Passwort ist falsch");
        }
        validatePassword(newPassword);
        users.updatePassword(user.id(), PasswordHasher.hash(newPassword));
        users.deleteOtherTokens(user.id(), currentToken == null ? null : sha256(currentToken));
    }

    static void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Das Passwort muss mindestens " + MIN_PASSWORD_LENGTH + " Zeichen lang sein");
        }
    }

    static String normalizeEmail(String email) {
        String e = normalizeEmailLenient(email);
        if (e.isEmpty() || !e.contains("@")) {
            throw new IllegalArgumentException("Bitte eine gültige E-Mail-Adresse angeben");
        }
        return e;
    }

    private static String normalizeEmailLenient(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
