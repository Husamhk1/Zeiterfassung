package timesheet.service;

import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import timesheet.dao.EmployeeDao;
import timesheet.dao.ProjectDao;
import timesheet.dao.TimeRecordDao;
import timesheet.model.OverlapException;
import timesheet.model.TimeRecord;

/**
 * Regeln für Zeitbuchungen: Mitarbeiter und Projekt müssen existieren, und eine Buchung darf sich nicht
 * mit einer anderen desselben Mitarbeiters für denselben Kunden überschneiden.
 *
 * <p>Prüfen und Speichern laufen unter einer Sperre in einer Transaktion. So können zwei gleichzeitige
 * Anfragen (Doppelklick, Handy und PC) nicht beide die Prüfung bestehen und sich überschneidende
 * Buchungen anlegen. Die Sperre reicht, weil die App als ein Prozess auf eine SQLite-Datei zugreift.
 */
@Service
public class TimeRecordService {

    private static final DateTimeFormatter DATE_DE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME_DE = DateTimeFormatter.ofPattern("HH:mm");

    private final TimeRecordDao records;
    private final EmployeeDao employees;
    private final ProjectDao projects;
    private final TransactionTemplate tx;
    private final Object writeLock = new Object();

    public TimeRecordService(TimeRecordDao records, EmployeeDao employees, ProjectDao projects, TransactionTemplate tx) {
        this.records = records;
        this.employees = employees;
        this.projects = projects;
        this.tx = tx;
    }

    public TimeRecord create(TimeRecord t) {
        synchronized (writeLock) {
            return tx.execute(status -> {
                checkReferences(t);
                checkOverlap(t, null);
                return records.insert(t);
            });
        }
    }

    /** Gibt {@code false} zurück, wenn es die ID nicht gibt. */
    public boolean update(int id, TimeRecord t) {
        synchronized (writeLock) {
            return tx.execute(status -> {
                checkReferences(t);
                checkOverlap(t, id);
                return records.update(id, t);
            });
        }
    }

    public boolean delete(int id) {
        return records.delete(id);
    }

    private void checkReferences(TimeRecord t) {
        if (!employees.exists(t.getEmployeeId())) {
            throw new IllegalArgumentException("Mitarbeiter " + t.getEmployeeId() + " existiert nicht");
        }
        if (!projects.exists(t.getProjectId())) {
            throw new IllegalArgumentException("Projekt " + t.getProjectId() + " existiert nicht");
        }
    }

    private void checkOverlap(TimeRecord t, Integer excludeId) {
        records.findConflicting(t.getEmployeeId(), t.getProjectId(), t.getStart(), t.getEnd(), excludeId)
                .ifPresent(o -> {
                    String project = projects.findById(o.getProjectId())
                            .map(p -> " (" + p.getProjectNumber() + " – " + p.getProjectName()
                                    + (p.getKundeName() == null ? ", ohne Kunde" : ", gleicher Kunde " + p.getKundeName()) + ")")
                            .orElse("");
                    boolean nextDay = !o.getEnd().toLocalDate().equals(o.getStart().toLocalDate());
                    throw new OverlapException("Überschneidet sich mit der Buchung am " + o.getStart().format(DATE_DE)
                            + " von " + o.getStart().format(TIME_DE) + " bis " + o.getEnd().format(TIME_DE)
                            + (nextDay ? " (Folgetag)" : "") + project);
                });
    }
}
