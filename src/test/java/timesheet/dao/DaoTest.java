package timesheet.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import timesheet.db.Database;
import timesheet.model.Employee;
import timesheet.model.OverlapException;
import timesheet.model.Project;
import timesheet.model.TimeRecord;
import timesheet.service.TimeRecordService;

/**
 * DAOs und Buchungsregeln gegen eine echte SQLite-Datenbank – ohne Spring-Kontext.
 * Jeder Test bekommt eine eigene, leere Datenbank in einem temporären Ordner.
 */
class DaoTest {

    @TempDir
    Path tempDir;

    private JdbcTemplate jdbc;
    private EmployeeDao employees;
    private ProjectDao projects;
    private TimeRecordDao records;
    private TimeRecordService bookings;

    @BeforeEach
    void setUp() {
        DataSource ds = Database.dataSource(tempDir.resolve("test.db"));
        jdbc = new JdbcTemplate(ds);
        Database.initSchema(jdbc);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        employees = new EmployeeDao(jdbc);
        projects = new ProjectDao(jdbc, tx);
        records = new TimeRecordDao(jdbc);
        bookings = new TimeRecordService(records, employees, projects, tx);
    }

    /** Summe der Netto-Arbeitszeit eines Mitarbeiters im Zeitraum. */
    private Duration workTime(int employeeId, LocalDate from, LocalDate to) {
        return records.find(employeeId, null, null, from, to).stream()
                .map(TimeRecord::getWorkDuration).reduce(Duration.ZERO, Duration::plus);
    }

    private List<TimeRecord> allOf(int employeeId) {
        return records.find(employeeId, null, null, null, null);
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
        assertThrows(ConflictException.class,
                () -> employees.create(new Employee("Maxi", "Muster", "max@example.com", null)));
    }

    @Test
    void unbekannteIdLiefertLeeresOptionalStattNull() {
        assertTrue(employees.findById(999).isEmpty());
        assertTrue(projects.findById(999).isEmpty());
    }

    @Test
    void projektnummerUndNameSindNichtVertauscht() {
        Project p = projects.create(new Project("SDLZ103893", "Siegen","Kunde1" ,"Beschreibung"));
        Project loaded = projects.findById(p.getId()).orElseThrow();
        assertEquals("SDLZ103893", loaded.getProjectNumber());
        assertEquals("Siegen", loaded.getProjectName());
    }

    @Test
    void kundeWirdGespeichertUndGeaendert() {
        Project p = projects.create(new Project("P1", "Projekt", "Hoffmann AG", null));
        assertEquals("Hoffmann AG", projects.findById(p.getId()).orElseThrow().getKundeName());
        projects.update(p.getId(), new Project("P1", "Projekt", "Schulz GmbH", null));
        assertEquals("Schulz GmbH", projects.findById(p.getId()).orElseThrow().getKundeName());
    }

    @Test
    void ueberschneidungNurBeiAnderemKundenErlaubt() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project kundeA1 = projects.create(new Project("A1", "Migration", "Kunde A", null));
        Project kundeA2 = projects.create(new Project("A2", "Support", "Kunde A", null));
        Project kundeB = projects.create(new Project("B1", "Website", "Kunde B", null));
        LocalDate day = LocalDate.of(2026, 12, 18);
        bookings.create(TimeRecord.of(e.getId(), kundeA1.getId(), day, "8:00", "12:00", 0, null));

        // anderer Kunde: parallel erlaubt, beide Zeiten zählen voll
        bookings.create(TimeRecord.of(e.getId(), kundeB.getId(), day, "10:00", "14:00", 0, null));
        assertEquals(Duration.ofHours(8), workTime(e.getId(), day, day));

        // gleicher Kunde (anderes Projekt): weiterhin gesperrt
        OverlapException ex = assertThrows(OverlapException.class,
                () -> bookings.create(TimeRecord.of(e.getId(), kundeA2.getId(), day, "11:00", "13:00", 0, null)));
        assertTrue(ex.getMessage().contains("gleicher Kunde Kunde A"));
        // und auch mit der Buchung von Kunde B darf sich eine zweite B-Buchung nicht überschneiden
        assertThrows(OverlapException.class,
                () -> bookings.create(TimeRecord.of(e.getId(), kundeB.getId(), day, "13:00", "15:00", 0, null)));
    }

    @Test
    void ueberschneidungMitProjektOhneKundeBleibtGesperrt() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project ohneKunde = projects.create(new Project("ALT", "Altprojekt", null, null));
        Project kundeB = projects.create(new Project("B1", "Website", "Kunde B", null));
        LocalDate day = LocalDate.of(2026, 12, 18);
        bookings.create(TimeRecord.of(e.getId(), ohneKunde.getId(), day, "8:00", "12:00", 0, null));
        assertThrows(OverlapException.class,
                () -> bookings.create(TimeRecord.of(e.getId(), kundeB.getId(), day, "10:00", "14:00", 0, null)));
    }

    @Test
    void buchungenNachKundeFiltern() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project a1 = projects.create(new Project("A1", "Shop", "Hoffmann AG", null));
        Project a2 = projects.create(new Project("A2", "App", "Hoffmann AG", null));
        Project b1 = projects.create(new Project("B1", "Website", "Schulz GmbH", null));
        LocalDate day = LocalDate.of(2026, 12, 15);
        bookings.create(TimeRecord.of(e.getId(), a1.getId(), day, "8:00", "10:00", 0, null));
        bookings.create(TimeRecord.of(e.getId(), a2.getId(), day, "10:00", "12:00", 0, null));
        bookings.create(TimeRecord.of(e.getId(), b1.getId(), day, "13:00", "17:00", 0, null));
        assertEquals(2, records.find(null, null, "Hoffmann AG", null, null).size());
        assertEquals(1, records.find(e.getId(), null, "Schulz GmbH", day, day).size());
        assertEquals(1, records.find(null, a2.getId(), "Hoffmann AG", null, null).size());
        assertEquals(0, records.find(null, b1.getId(), "Hoffmann AG", null, null).size());
        assertEquals(3, records.find(null, null, "", null, null).size()); // leer = alle
    }

    @Test
    void alteDatenbankWirdBeimStartAktualisiert() {
        // Datenbank im alten Stand: projects ohne kunde_name, dazu die frühere Tabelle absences
        JdbcTemplate alt = new JdbcTemplate(Database.dataSource(tempDir.resolve("alt.db")));
        alt.execute("CREATE TABLE projects (project_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "project_number TEXT NOT NULL UNIQUE, project_name TEXT NOT NULL, description TEXT)");
        alt.execute("INSERT INTO projects (project_number, project_name) VALUES ('ALT-1', 'Altes Projekt')");
        alt.execute("CREATE TABLE absences (absence_id INTEGER PRIMARY KEY)");
        Database.initSchema(alt);
        Database.initSchema(alt); // zweiter Start: alles schon aktuell, kein Fehler

        assertEquals(0, (int) alt.queryForObject(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'absences'", Integer.class));
        ProjectDao altProjects = new ProjectDao(alt, null);
        Project altesProjekt = altProjects.findAll().get(0);
        assertEquals("ALT-1", altesProjekt.getProjectNumber());
        assertNull(altesProjekt.getKundeName()); // alte Projekte haben noch keinen Kunden
        Project neu = altProjects.create(new Project("NEU-1", "Neues Projekt", "Kunde X", null));
        assertEquals("Kunde X", altProjects.findById(neu.getId()).orElseThrow().getKundeName());
    }

    @Test
    void zeitbuchungWirdMitAllenFeldernKorrektGespeichert() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Projekt","Kunde1", null));
        TimeRecord t = bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 15),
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
        Project p = projects.create(new Project("P1", "Projekt","Kunde1", null));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> bookings.create(
                TimeRecord.of(13212, p.getId(), LocalDate.of(2026, 12, 15), "9:00", "18:00", 0, null)));
        assertEquals("Mitarbeiter 13212 existiert nicht", ex.getMessage());
    }

    @Test
    void buchungFuerUnbekanntesProjektWirdAbgelehnt() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        assertThrows(IllegalArgumentException.class, () -> bookings.create(
                TimeRecord.of(e.getId(), 54646, LocalDate.of(2026, 12, 15), "9:00", "18:00", 0, null)));
    }

    @Test
    void fremdschluesselWerdenAuchDirektInDerDatenbankGeprueft() {
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO time_records "
                + "(employee_id, project_id, start_time, end_time) VALUES (1, 1, '2026-12-15T08:00:00', '2026-12-15T09:00:00')"));
    }

    @Test
    void summeDerArbeitszeitImZeitraum() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Projekt", "Kunde1",null));
        bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 1), "8:00", "17:00", 60, null));
        bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 31), "9:00", "13:30", 0, null));
        bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2027, 1, 1), "9:00", "17:00", 0, null));

        List<TimeRecord> december = records.find(e.getId(), null, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        assertEquals(2, december.size());
        assertEquals(Duration.ofMinutes(8 * 60 + 4 * 60 + 30),
                workTime(e.getId(), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
    }

    @Test
    void mitarbeiterAendernUndLoeschen() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        assertTrue(employees.update(e.getId(), new Employee("Max", "Muster", "max.m@example.com", "Teamleiter")));
        Employee loaded = employees.findById(e.getId()).orElseThrow();
        assertEquals("Muster", loaded.getLastName());
        assertEquals("Teamleiter", loaded.getPosition());
        assertTrue(employees.delete(e.getId()));
        assertTrue(employees.findById(e.getId()).isEmpty());
        assertFalse(employees.update(999, new Employee("A", "B", "c@d.de", null)));
        assertFalse(employees.delete(999));
    }

    @Test
    void mitarbeiterMitBuchungenKannNichtGeloeschtWerden() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Projekt","Kunde1", null));
        bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 15), "8:00", "9:00", 0, null));
        assertThrows(ConflictException.class, () -> employees.delete(e.getId()));
        assertThrows(ConflictException.class, () -> projects.delete(p.getId()));
    }

    @Test
    void buchungAendernUndLoeschen() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Projekt","Kunde1", null));
        TimeRecord t = bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 15), "8:00", "9:00", 0, null));
        assertTrue(bookings.update(t.getId(),
                TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 16), "10:00", "12:30", 15, "geändert")));
        TimeRecord loaded = records.findById(t.getId()).orElseThrow();
        assertEquals("geändert", loaded.getComment());
        assertEquals(LocalDateTime.of(2026, 12, 16, 10, 0), loaded.getStart());
        assertTrue(bookings.delete(t.getId()));
        assertTrue(records.find(null, null, null, null, null).isEmpty());
    }

    @Test
    void suchenMitOptionalenFiltern() {
        Employee a = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Employee b = employees.create(new Employee("Erika", "Musterfrau", "erika@example.com", null));
        Project p1 = projects.create(new Project("P1", "Projekt 1","Kunde1", null));
        Project p2 = projects.create(new Project("P2", "Projekt 2", "Kunde1",null));
        bookings.create(TimeRecord.of(a.getId(), p1.getId(), LocalDate.of(2026, 11, 30), "8:00", "9:00", 0, null));
        bookings.create(TimeRecord.of(a.getId(), p2.getId(), LocalDate.of(2026, 12, 1), "8:00", "9:00", 0, null));
        bookings.create(TimeRecord.of(b.getId(), p1.getId(), LocalDate.of(2026, 12, 2), "8:00", "9:00", 0, null));

        assertEquals(3, records.find(null, null, null, null, null).size());
        assertEquals(2, records.find(a.getId(), null, null, null, null).size());
        assertEquals(2, records.find(null, p1.getId(), null, null, null).size());
        assertEquals(2, records.find(null, null, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).size());
        assertEquals(1, records.find(a.getId(), null, null, LocalDate.of(2026, 12, 1), null).size());
    }

    @Test
    void projektOhneZuordnungIstFuerAlleOffen() {
        Employee a = employees.create(new Employee("Anna", "A", "anna@example.com", null));
        Project p = projects.create(new Project("P1", "Offen", "Kunde1",null));
        assertTrue(projects.findMemberIds(p.getId()).isEmpty());
        assertTrue(projects.isOpenFor(p.getId(), a.getId()));
    }

    @Test
    void zugeordnetesProjektNurFuerMitglieder() {
        Employee a = employees.create(new Employee("Anna", "A", "anna@example.com", null));
        Employee b = employees.create(new Employee("Ben", "B", "ben@example.com", null));
        Project p = projects.create(new Project("P1", "Nur Anna","Kunde1", null));
        projects.setMembers(p.getId(), List.of(a.getId(), a.getId())); // doppelte IDs stören nicht
        assertEquals(List.of(a.getId()), projects.findMemberIds(p.getId()));
        assertTrue(projects.isOpenFor(p.getId(), a.getId()));
        assertFalse(projects.isOpenFor(p.getId(), b.getId()));

        projects.setMembers(p.getId(), List.of()); // wieder für alle offen
        assertTrue(projects.isOpenFor(p.getId(), b.getId()));
    }

    @Test
    void sichtbareProjekteEinesMitarbeiters() {
        Employee a = employees.create(new Employee("Anna", "A", "anna@example.com", null));
        Employee b = employees.create(new Employee("Ben", "B", "ben@example.com", null));
        Project offen = projects.create(new Project("P1", "Offen","Kunde1", null));
        Project nurAnna = projects.create(new Project("P2", "Nur Anna","Kunde1", null));
        Project nurBen = projects.create(new Project("P3", "Nur Ben", "Kunde1",null));
        // Ben hat auf P2 gebucht, bevor es Anna zugeordnet wurde
        bookings.create(TimeRecord.of(b.getId(), nurAnna.getId(), LocalDate.of(2026, 12, 1), "8:00", "9:00", 0, null));
        projects.setMembers(nurAnna.getId(), List.of(a.getId()));
        projects.setMembers(nurBen.getId(), List.of(b.getId()));

        List<ProjectDao.ProjectForEmployee> anna = projects.findVisibleFor(a.getId());
        assertEquals(List.of("P1", "P2"), anna.stream().map(v -> v.project().getProjectNumber()).toList());
        assertTrue(anna.stream().allMatch(ProjectDao.ProjectForEmployee::bookable));

        List<ProjectDao.ProjectForEmployee> ben = projects.findVisibleFor(b.getId());
        assertEquals(List.of("P1", "P2", "P3"), ben.stream().map(v -> v.project().getProjectNumber()).toList());
        assertFalse(ben.get(1).bookable()); // P2: nur noch wegen alter Buchung sichtbar
        assertEquals(1, allOf(b.getId()).size()); // Buchung bleibt erhalten
        assertTrue(offen.getId() > 0);
    }

    @Test
    void zuordnungMitUnbekanntemMitarbeiterWirdAbgelehnt() {
        Project p = projects.create(new Project("P1", "Projekt", "Kunde1",null));
        assertThrows(ConflictException.class, () -> projects.setMembers(p.getId(), List.of(999)));
        assertTrue(projects.findMemberIds(p.getId()).isEmpty()); // Transaktion zurückgerollt
    }

    @Test
    void ueberschneidendeBuchungWirdAbgelehnt() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Kunde A", "Kunde1",null));
        LocalDate day = LocalDate.of(2026, 12, 17);
        bookings.create(TimeRecord.of(e.getId(), p.getId(), day, "8:00", "11:30", 0, null));
        bookings.create(TimeRecord.of(e.getId(), p.getId(), day, "11:30", "15:00", 0, null)); // anschließend: ok
        OverlapException ex = assertThrows(OverlapException.class,
                () -> bookings.create(TimeRecord.of(e.getId(), p.getId(), day, "14:00", "16:00", 0, null)));
        assertEquals("Überschneidet sich mit der Buchung am 17.12.2026 von 11:30 bis 15:00 (P1 – Kunde A, gleicher Kunde Kunde1)", ex.getMessage());
        assertEquals(2, allOf(e.getId()).size());
    }

    @Test
    void nachtschichtZaehltAuchAmFolgetag() {
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Kunde A", "Kunde1",null));
        bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 16), "22:00", "6:00", 30, null));
        assertThrows(OverlapException.class,
                () -> bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 17), "5:00", "9:00", 0, null)));
        bookings.create(TimeRecord.of(e.getId(), p.getId(), LocalDate.of(2026, 12, 17), "6:00", "9:00", 0, null));
    }

    @Test
    void gleichzeitigeBuchungenUeberschneidenSichNicht() throws Exception {
        // Zwei Anfragen fast gleichzeitig (Doppelklick, Handy und PC): nur eine darf durchkommen
        Employee e = employees.create(new Employee("Max", "Mustermann", "max@example.com", null));
        Project p = projects.create(new Project("P1", "Projekt", "Kunde1", null));
        LocalDate day = LocalDate.of(2026, 12, 18);
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<Thread> all = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Thread t = new Thread(() -> {
                try {
                    start.await();
                    bookings.create(TimeRecord.of(e.getId(), p.getId(), day, "8:00", "12:00", 0, null));
                    ok.incrementAndGet();
                } catch (OverlapException ex) {
                    rejected.incrementAndGet();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            all.add(t);
            t.start();
        }
        start.countDown();
        for (Thread t : all) {
            t.join();
        }
        assertEquals(1, ok.get());
        assertEquals(threads - 1, rejected.get());
        assertEquals(1, allOf(e.getId()).size());
    }

    @Test
    void doppelteProjektnummerWirdAbgelehnt() {
        projects.create(new Project("P1", "Projekt", "Kunde1", null));
        ConflictException ex = assertThrows(ConflictException.class,
                () -> projects.create(new Project("P1", "Anderes", "Kunde2", null)));
        assertEquals("Es gibt bereits ein Projekt mit der Nummer P1", ex.getMessage());
    }

}
