package timesheet;

import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import timesheet.auth.PasswordHasher;
import timesheet.auth.Role;
import timesheet.dao.EmployeeDao;
import timesheet.dao.ProjectDao;
import timesheet.dao.UserDao;
import timesheet.model.Employee;
import timesheet.model.Project;
import timesheet.model.TimeRecord;
import timesheet.service.TimeRecordService;

/**
 * Legt beim Start Beispieldaten und zwei Demo-Konten an – nur mit {@code zeiterfassung.demo=true}
 * und nur, wenn die Datenbank noch leer ist. Für echte Testdaten siehe Ordner {@code testdaten}.
 */
@Component
@ConditionalOnProperty(name = "zeiterfassung.demo", havingValue = "true")
public class DemoData implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(DemoData.class);
    private static final String DEMO_PASSWORD = "demo-passwort"; // nur zum Ausprobieren, nie im echten Betrieb

    private final EmployeeDao employees;
    private final ProjectDao projects;
    private final TimeRecordService records;
    private final UserDao users;

    public DemoData(EmployeeDao employees, ProjectDao projects, TimeRecordService records, UserDao users) {
        this.employees = employees;
        this.projects = projects;
        this.records = records;
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!employees.findAll().isEmpty()) {
            LOGGER.info("Datenbank enthält bereits Daten – Demo-Daten werden nicht angelegt.");
            return;
        }
        Employee max = employees.create(new Employee("Max", "Mustermann", "max.mustermann@example.com", "Consultant"));
        Employee erika = employees.create(new Employee("Erika", "Musterfrau", "erika.musterfrau@example.com", "Entwicklerin"));
        Project website = projects.create(new Project("PRJ-001", "Website-Relaunch", "Schulz GmbH", "Neue Firmenwebsite"));
        Project intern = projects.create(new Project("PRJ-002", "Interne Entwicklung", "Eigene Firma", null));

        LocalDate today = LocalDate.now();
        records.create(TimeRecord.of(max.getId(), website.getId(), today.minusDays(2), "8:00", "17:00", 60, "Konzept"));
        records.create(TimeRecord.of(max.getId(), intern.getId(), today.minusDays(1), "9:15", "13:45", 0, "Meeting"));
        records.create(TimeRecord.of(erika.getId(), intern.getId(), today.minusDays(1), "22:00", "6:00", 30, "Nachtschicht"));

        users.create(max.getEmail(), PasswordHasher.hash(DEMO_PASSWORD), Role.ADMIN, max.getId());
        users.create(erika.getEmail(), PasswordHasher.hash(DEMO_PASSWORD), Role.EMPLOYEE, erika.getId());
        LOGGER.info("Demo-Daten angelegt. Anmelden mit {} (Admin) oder {} (Mitarbeiterin), Passwort: {}",
                max.getEmail(), erika.getEmail(), DEMO_PASSWORD);
    }
}
