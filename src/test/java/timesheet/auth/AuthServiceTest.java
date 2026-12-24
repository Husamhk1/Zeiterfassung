package timesheet.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import timesheet.dao.EmployeeDao;
import timesheet.dao.UserDao;
import timesheet.db.Database;
import timesheet.model.Employee;

class AuthServiceTest {

    private static final String CODE = "chef-code-2026";

    @TempDir
    Path tempDir;

    private UserDao users;
    private EmployeeDao employees;
    private AuthService auth;

    @BeforeEach
    void setUp() {
        JdbcTemplate jdbc = new JdbcTemplate(Database.dataSource(tempDir.resolve("auth.db")));
        Database.initSchema(jdbc);
        users = new UserDao(jdbc);
        employees = new EmployeeDao(jdbc);
        auth = new AuthService(users, employees, CODE, Duration.ofHours(12));
    }

    @Test
    void ohneCodeWirdManMitarbeiter() {
        User u = auth.register("Erika", "Musterfrau", "Erika@Example.com", "passwort123", null);
        assertEquals(Role.EMPLOYEE, u.role());
        assertEquals("erika@example.com", u.email());
        assertTrue(employees.findById(u.employeeId()).isPresent());
    }

    @Test
    void mitRichtigemCodeWirdManAdmin() {
        assertEquals(Role.ADMIN, auth.register("Chef", "Boss", "chef@example.com", "passwort123", CODE).role());
    }

    @Test
    void falscherCodeWirdAbgelehnt() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> auth.register("A", "B", "a@example.com", "passwort123", "falsch"));
        assertEquals("Der Admin-Code ist falsch", ex.getMessage());
        assertTrue(users.findByEmail("a@example.com").isEmpty());
    }

    @Test
    void ohneEingerichtetenCodeGibtEsKeineAdminRegistrierung() {
        AuthService noCode = new AuthService(users, employees, "", Duration.ofHours(12));
        assertThrows(IllegalArgumentException.class,
                () -> noCode.register("A", "B", "a@example.com", "passwort123", "irgendwas"));
    }

    @Test
    void kurzesPasswortWirdAbgelehnt() {
        assertThrows(IllegalArgumentException.class, () -> auth.register("A", "B", "a@example.com", "kurz", null));
    }

    @Test
    void doppelteEmailWirdAbgelehnt() {
        auth.register("A", "B", "a@example.com", "passwort123", null);
        assertThrows(IllegalArgumentException.class, () -> auth.register("C", "D", "A@example.com", "passwort123", null));
    }

    @Test
    void vorhandenerMitarbeiterWirdVerknuepft() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", "Consultant"));
        User u = auth.register("Max", "Mustermann", "max@example.com", "passwort123", null);
        assertEquals((int) e.getId(), u.employeeId());
        assertEquals(1, employees.findAll().size());
    }

    @Test
    void anmeldenTokenPruefenUndAbmelden() {
        User u = auth.register("A", "B", "a@example.com", "passwort123", null);
        AuthService.Session s = auth.login(" A@Example.com ", "passwort123");
        assertEquals(u.id(), auth.authenticate(s.token()).orElseThrow().id());

        auth.logout(s.token());
        assertTrue(auth.authenticate(s.token()).isEmpty());
    }

    @Test
    void falschesPasswortOderUnbekannteEmailGebenGleicheMeldung() {
        auth.register("A", "B", "a@example.com", "passwort123", null);
        UnauthorizedException wrongPw = assertThrows(UnauthorizedException.class, () -> auth.login("a@example.com", "falsch123"));
        UnauthorizedException unknown = assertThrows(UnauthorizedException.class, () -> auth.login("x@example.com", "passwort123"));
        assertEquals(wrongPw.getMessage(), unknown.getMessage());
    }

    @Test
    void abgelaufenesTokenIstUngueltig() {
        AuthService shortLived = new AuthService(users, employees, CODE, Duration.ofSeconds(-1));
        shortLived.register("A", "B", "a@example.com", "passwort123", null);
        AuthService.Session s = shortLived.login("a@example.com", "passwort123");
        assertTrue(shortLived.authenticate(s.token()).isEmpty());
    }

    @Test
    void unbekanntesTokenIstUngueltig() {
        assertTrue(auth.authenticate("ausgedacht").isEmpty());
        assertTrue(auth.authenticate(null).isEmpty());
    }

    @Test
    void passwortAendern() {
        User u = auth.register("A", "B", "a@example.com", "passwort123", null);
        assertThrows(IllegalArgumentException.class, () -> auth.changePassword(u, "falsch", "neuesPasswort1", null));
        auth.changePassword(u, "passwort123", "neuesPasswort1", null);
        assertThrows(UnauthorizedException.class, () -> auth.login("a@example.com", "passwort123"));
        auth.login("a@example.com", "neuesPasswort1");
    }

    // ---------- Admin-Code für Rollenänderungen ----------

    @Test
    void richtigerAdminCodeWirdAkzeptiert() {
        User u = auth.register("A", "B", "a@example.com", "passwort123", null);
        auth.verifyAdminCode(u, CODE);
        auth.verifyAdminCode(u, "  " + CODE + "  "); // Leerzeichen am Rand egal
    }

    @Test
    void fehlenderOderFalscherAdminCodeWirdAbgelehnt() {
        User u = auth.register("A", "B", "a@example.com", "passwort123", null);
        assertEquals("Bitte den Admin-Code eingeben",
                assertThrows(IllegalArgumentException.class, () -> auth.verifyAdminCode(u, "")).getMessage());
        assertEquals("Der Admin-Code ist falsch (noch 4 Versuche)",
                assertThrows(IllegalArgumentException.class, () -> auth.verifyAdminCode(u, "falsch")).getMessage());
    }

    @Test
    void nachFuenfFehlversuchenGesperrtAuchMitRichtigemCode() {
        User u = auth.register("A", "B", "a@example.com", "passwort123", null);
        for (int i = 1; i < AuthService.MAX_CODE_ATTEMPTS; i++) {
            assertThrows(IllegalArgumentException.class, () -> auth.verifyAdminCode(u, "falsch"));
        }
        assertThrows(TooManyAttemptsException.class, () -> auth.verifyAdminCode(u, "falsch"));
        assertThrows(TooManyAttemptsException.class, () -> auth.verifyAdminCode(u, CODE)); // gesperrt
        // Andere Benutzer sind nicht betroffen
        User other = auth.register("C", "D", "c@example.com", "passwort123", null);
        auth.verifyAdminCode(other, CODE);
    }

    @Test
    void erfolgreicherCodeSetztFehlversucheZurueck() {
        User u = auth.register("A", "B", "a@example.com", "passwort123", null);
        for (int i = 1; i < AuthService.MAX_CODE_ATTEMPTS; i++) {
            assertThrows(IllegalArgumentException.class, () -> auth.verifyAdminCode(u, "falsch"));
        }
        auth.verifyAdminCode(u, CODE);
        assertEquals("Der Admin-Code ist falsch (noch 4 Versuche)",
                assertThrows(IllegalArgumentException.class, () -> auth.verifyAdminCode(u, "falsch")).getMessage());
    }

    @Test
    void ohneEingerichtetenCodeKeineRollenaenderung() {
        AuthService noCode = new AuthService(users, employees, "", Duration.ofHours(12));
        User u = noCode.register("A", "B", "a@example.com", "passwort123", null);
        assertThrows(IllegalArgumentException.class, () -> noCode.verifyAdminCode(u, "egal"));
    }

    @Test
    void passwortAendernMeldetAndereSitzungenAb() {
        User u = auth.register("Erika", "Musterfrau", "erika@example.com", "passwort123", null);
        AuthService.Session handy = auth.login("erika@example.com", "passwort123");
        AuthService.Session laptop = auth.login("erika@example.com", "passwort123");
        AuthService.Session fremdesGeraet = auth.login("erika@example.com", "passwort123");

        // Geändert wird am Laptop: Laptop bleibt angemeldet, alle anderen Geräte sind abgemeldet
        auth.changePassword(u, "passwort123", "neuesPasswort1", laptop.token());
        assertTrue(auth.authenticate(laptop.token()).isPresent());
        assertTrue(auth.authenticate(handy.token()).isEmpty());
        assertTrue(auth.authenticate(fremdesGeraet.token()).isEmpty());
        // Andere Konten sind nicht betroffen
        auth.register("Max", "Muster", "max@example.com", "passwort123", null);
        AuthService.Session max = auth.login("max@example.com", "passwort123");
        auth.changePassword(u, "neuesPasswort1", "nochNeuer123", laptop.token());
        assertTrue(auth.authenticate(max.token()).isPresent());
    }

}
