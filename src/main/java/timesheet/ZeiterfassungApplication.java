package timesheet;

import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import timesheet.auth.AuthService;
import timesheet.dao.EmployeeDao;
import timesheet.dao.ProjectDao;
import timesheet.dao.RoleRequestDao;
import timesheet.dao.TimeRecordDao;
import timesheet.dao.UserDao;
import timesheet.db.Database;
import timesheet.model.Employee;
import timesheet.model.Project;
import timesheet.model.TimeRecord;

/**
 * Startet die Zeiterfassung als Web-Anwendung.
 * REST-API unter http://localhost:8080/api, die React-Oberfläche unter http://localhost:8080/.
 */
@SpringBootApplication
public class ZeiterfassungApplication {

    private static final Logger LOGGER = LoggerFactory.getLogger(ZeiterfassungApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(ZeiterfassungApplication.class, args);
    }

    /**
     * Pfad aus {@code zeiterfassung.db} (application.properties, {@code --zeiterfassung.db=...}
     * oder Umgebungsvariable {@code ZEITERFASSUNG_DB}).
     */
    @Bean
    public Database database(@Value("${zeiterfassung.db:" + Database.DEFAULT_PATH + "}") String path) {
        Database db = new Database(Paths.get(path));
        db.initSchema();
        return db;
    }

    @Bean
    public EmployeeDao employeeDao(Database db) {
        return new EmployeeDao(db);
    }

    @Bean
    public ProjectDao projectDao(Database db) {
        return new ProjectDao(db);
    }

    @Bean
    public TimeRecordDao timeRecordDao(Database db) {
        return new TimeRecordDao(db);
    }

    @Bean
    public UserDao userDao(Database db) {
        return new UserDao(db);
    }

    @Bean
    public RoleRequestDao roleRequestDao(Database db) {
        return new RoleRequestDao(db);
    }

    /**
     * Admin-Code aus {@code zeiterfassung.admin-code} (bzw. Umgebungsvariable {@code ZEITERFASSUNG_ADMIN_CODE}).
     * Ist er leer, kann sich niemand als Admin registrieren.
     */
    @Bean
    public AuthService authService(UserDao users, EmployeeDao employees,
                                   @Value("${zeiterfassung.admin-code:}") String adminCode,
                                   @Value("${zeiterfassung.login-hours:12}") long loginHours) {
        if (adminCode.isBlank()) {
            LOGGER.warn("Kein Admin-Code gesetzt (zeiterfassung.admin-code) – Admin-Registrierung ist abgeschaltet.");
        } else if (adminCode.length() < 8) {
            LOGGER.warn("Der Admin-Code ist kürzer als 8 Zeichen – bitte einen längeren, schwer zu erratenden Code wählen.");
        }
        return new AuthService(users, employees, adminCode, Duration.ofHours(loginHours));
    }

    /** Legt Beispieldaten an, wenn {@code zeiterfassung.demo=true} gesetzt ist und die DB leer ist. */
    @Bean
    public ApplicationRunner demoData(@Value("${zeiterfassung.demo:false}") boolean demo,
                                      EmployeeDao employees, ProjectDao projects, TimeRecordDao records,
                                      UserDao users) {
        return args -> {
            if (!demo) {
                return;
            }
            if (!employees.findAll().isEmpty()) {
                LOGGER.info("Datenbank enthält bereits Daten – Demo-Daten werden nicht angelegt.");
                return;
            }
            Employee max = employees.create(new Employee("Max", "Mustermann", "max.mustermann@example.com", "Consultant"));
            Employee erika = employees.create(new Employee("Erika", "Musterfrau", "erika.musterfrau@example.com", "Entwicklerin"));
            Project p1 = projects.create(new Project("PRJ-001", "Website-Relaunch", "Kunde1","Neue Firmenwebsite"));
            Project p2 = projects.create(new Project("PRJ-002", "Interne Entwicklung", "Kunde2",null));

            LocalDate today = LocalDate.now();
            records.create(TimeRecord.of(max.getId(), p1.getId(), today.minusDays(2), "8:00", "17:00", 60, "Konzept"));
            records.create(TimeRecord.of(max.getId(), p2.getId(), today.minusDays(1), "9:15", "13:45", 0, "Meeting"));
            records.create(TimeRecord.of(erika.getId(), p2.getId(), today.minusDays(1), "22:00", "6:00", 30, "Nachtschicht"));
            // Demo-Konten (Passwörter nur für Tests – im echten Betrieb nicht verwenden!)
            users.create(max.getEmail(), timesheet.auth.PasswordHasher.hash("demo-passwort"),
                    timesheet.auth.Role.ADMIN, max.getId());
            users.create(erika.getEmail(), timesheet.auth.PasswordHasher.hash("demo-passwort"),
                    timesheet.auth.Role.EMPLOYEE, erika.getId());
            LOGGER.info("Demo-Daten angelegt. Anmelden mit {} (Admin) oder {} (Mitarbeiterin), Passwort: demo-passwort",
                    max.getEmail(), erika.getEmail());
        };
    }
}
