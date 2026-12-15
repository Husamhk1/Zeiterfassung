package timesheet.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import timesheet.db.DataAccessException;
import timesheet.db.Database;
import timesheet.model.Employee;
import timesheet.model.Project;
import timesheet.model.TimeRecord;

/** Jeder Test bekommt eine eigene, leere Datenbank in einem temporären Ordner. */
class DaoTest {

    @TempDir
    Path tempDir;

    private Database db;
    private EmployeeDao employees;
    private ProjectDao projects;
    private TimeRecordDao records;

    @BeforeEach
    void setUp() {
        db = new Database(tempDir.resolve("test.db"));
        db.initSchema();
        employees = new EmployeeDao(db);
        projects = new ProjectDao(db);
        records = new TimeRecordDao(db);
    }

    @Test
    void mitarbeiterSpeichernUndLesen() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", "Consultant"));
        assertEquals(e, employees.findById(e.getId()).orElseThrow());
        assertEquals(1, employees.findAll().size());
    }

    @Test
    void doppelteEmailWirdAbgelehnt() {
        employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        assertThrows(DataAccessException.class,
                () -> employees.create(new Employee("Maxi", "Muster", "max@example.com", null)));
    }

    @Test
    void unbekannteIdLiefertLeeresOptionalStattNull() {
        assertTrue(employees.findById(999).isEmpty());
        assertTrue(projects.findById(999).isEmpty());
    }

    @Test
    void projektnummerUndNameSindNichtVertauscht() {
        Project p = projects.create(new Project("SDLZ103893", "Siegen", "Beschreibung"));
        Project loaded = projects.findById(p.getId()).orElseThrow();
        assertEquals("SDLZ103893", loaded.getProjectNumber());
        assertEquals("Siegen", loaded.getProjectName());
    }

    @Test
    void zeitbuchungWirdMitAllenFeldernKorrektGespeichert() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Projekt", null));
        TimeRecord t = records.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 15),
                "8:00", "17:00", 60, "testcomment"));

        TimeRecord loaded = records.findById(t.getId()).orElseThrow();
        assertEquals(t, loaded);
        assertEquals("testcomment", loaded.getComment());
        assertEquals(Duration.ofMinutes(60), loaded.getBreakTime());
        assertEquals(8.0, loaded.getWorkHours(), 0.0001);
        assertEquals(LocalDateTime.of(2026, 12, 15, 8, 0), loaded.getStart());
    }

    @Test
    void buchungFuerUnbekanntenMitarbeiterWirdAbgelehnt() {
        Project p = projects.create(new Project("P1", "Projekt", null));
        DataAccessException ex = assertThrows(DataAccessException.class, () -> records.create(
                TimeRecord.of(13212, p.getId(), LocalDate.of(2026, 12, 15), "9:00", "18:00", 0, null)));
        assertEquals("Mitarbeiter 13212 existiert nicht", ex.getMessage());
    }

    @Test
    void buchungFuerUnbekanntesProjektWirdAbgelehnt() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        assertThrows(DataAccessException.class, () -> records.create(
                TimeRecord.of(e.getId(), 54646, LocalDate.of(2026, 12, 15), "9:00", "18:00", 0, null)));
    }

    @Test
    void fremdschluesselWerdenAuchDirektInDerDatenbankGeprueft() throws SQLException {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("INSERT INTO time_records "
                     + "(employee_id, project_id, start_time, end_time) VALUES (1, 1, '2026-12-15T08:00:00', '2026-12-15T09:00:00')")) {
            assertThrows(SQLException.class, ps::executeUpdate);
        }
    }

    @Test
    void summeDerArbeitszeitImZeitraum() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Projekt", null));
        records.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 1), "8:00", "17:00", 60, null));
        records.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 31), "9:00", "13:30", 0, null));
        records.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2027, 1, 1), "9:00", "17:00", 0, null));

        List<TimeRecord> december = records.findByEmployeeBetween(e.getId(),
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        assertEquals(2, december.size());
        assertEquals(Duration.ofMinutes(8 * 60 + 4 * 60 + 30),
                records.totalWorkTime(e.getId(), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
    }
}
