package timesheet;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import timesheet.dao.EmployeeDao;
import timesheet.dao.ProjectDao;
import timesheet.dao.TimeRecordDao;
import timesheet.db.Database;
import timesheet.model.Employee;
import timesheet.model.Project;
import timesheet.model.TimeRecord;

/**
 * Einstiegspunkt. Legt die Datenbank an und zeigt den aktuellen Inhalt.
 * Mit dem Argument {@code --demo} werden einmalig Beispieldaten angelegt
 * (nur wenn die Datenbank noch leer ist) – Testdaten landen also nicht mehr
 * bei jedem Start in der echten Datenbank.
 */
public class Main {

    private static final Logger LOGGER = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        Database db = Database.fromConfiguration();
        db.initSchema();

        EmployeeDao employees = new EmployeeDao(db);
        ProjectDao projects = new ProjectDao(db);
        TimeRecordDao records = new TimeRecordDao(db);

        if (Arrays.asList(args).contains("--demo")) {
            insertDemoData(employees, projects, records);
        }

        System.out.println("\n=== Mitarbeiter ===");
        employees.findAll().forEach(System.out::println);
        System.out.println("\n=== Projekte ===");
        projects.findAll().forEach(System.out::println);
        System.out.println("\n=== Zeitbuchungen ===");
        records.findAll().forEach(System.out::println);

        LocalDate today = LocalDate.now();
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        System.out.println("\n=== Arbeitszeit im " + today.getMonth() + " " + today.getYear() + " ===");
        for (Employee e : employees.findAll()) {
            Duration total = records.totalWorkTime(e.getId(), monthStart, monthEnd);
            System.out.printf("%s: %d:%02d h%n", e.getFullName(), total.toHours(), total.toMinutesPart());
        }
    }

    private static void insertDemoData(EmployeeDao employees, ProjectDao projects, TimeRecordDao records) {
        if (!employees.findAll().isEmpty()) {
            LOGGER.info("Datenbank enthält bereits Daten – Demo-Daten werden nicht angelegt.");
            return;
        }
        Employee max = employees.create(new Employee("Max", "Mustermann", "max.mustermann@example.com", "Consultant"));
        Employee erika = employees.create(new Employee("Erika", "Musterfrau", "erika.musterfrau@example.com", "Entwicklerin"));
        Project p1 = projects.create(new Project("PRJ-001", "Website-Relaunch", "Neue Firmenwebsite"));
        Project p2 = projects.create(new Project("PRJ-002", "Interne Entwicklung", null));

        LocalDate today = LocalDate.now();
        List<TimeRecord> demo = List.of(
                TimeRecord.of(max.getId(), p1.getId(), today.withDayOfMonth(1), "8:00", "17:00", 60, "Konzept"),
                TimeRecord.of(max.getId(), p2.getId(), today.withDayOfMonth(2), "9:15", "13:45", 0, "Meeting"),
                TimeRecord.of(erika.getId(), p2.getId(), today.withDayOfMonth(1), "22:00", "6:00", 30, "Nachtschicht"));
        demo.forEach(records::create);
        LOGGER.info("Demo-Daten angelegt.");
    }
}
