package timesheet.web;

import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import timesheet.auth.Access;
import timesheet.auth.ForbiddenException;
import timesheet.auth.User;
import timesheet.dao.ProjectDao;
import timesheet.dao.TimeRecordDao;
import timesheet.model.TimeRecord;
import timesheet.service.TimeRecordService;
import timesheet.web.Dtos.TimeRecordDto;

/**
 * Zeitbuchungen. Admins dürfen alles. Mitarbeiter sehen, buchen, ändern und löschen
 * ausschließlich ihre eigenen Buchungen.
 */
@RestController
@RequestMapping("/api/time-records")
public class TimeRecordController {

    private final TimeRecordDao records;
    private final TimeRecordService service;
    private final ProjectDao projects;

    public TimeRecordController(TimeRecordDao records, TimeRecordService service, ProjectDao projects) {
        this.records = records;
        this.service = service;
        this.projects = projects;
    }

    /**
     * Alle Filter optional, z. B. {@code /api/time-records?employeeId=1&from=2026-12-01&to=2026-12-31}
     * oder {@code ?kunde=Hoffmann AG} (nur Buchungen auf Projekte dieses Kunden).
     * Für Mitarbeiter wird {@code employeeId} immer auf die eigene ID gesetzt.
     */
    @GetMapping
    public List<TimeRecordDto> list(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me,
                                    @RequestParam(required = false) Integer employeeId,
                                    @RequestParam(required = false) Integer projectId,
                                    @RequestParam(required = false) String kunde,
                                    @RequestParam(required = false) String from,
                                    @RequestParam(required = false) String to) {
        if (!me.isAdmin()) {
            if (employeeId != null) {
                Access.requireSelfOrAdmin(me, employeeId, "Kein Zugriff auf Buchungen anderer Mitarbeiter");
            }
            employeeId = me.employeeId();
        }
        LocalDate fromDate = from == null || from.isBlank() ? null : Dtos.parseDate(from);
        LocalDate toDate = to == null || to.isBlank() ? null : Dtos.parseDate(to);
        return records.find(employeeId, projectId, kunde, fromDate, toDate).stream().map(TimeRecordDto::from).toList();
    }

    @GetMapping("/{id}")
    public TimeRecordDto get(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        return TimeRecordDto.from(loadOwn(me, id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TimeRecordDto create(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me,
                                @RequestBody TimeRecordDto dto) {
        TimeRecord t = dto.toModel();
        requireOwnEmployee(me, t.getEmployeeId());
        requireProjectOpen(me, t.getProjectId());
        return TimeRecordDto.from(service.create(t));
    }

    @PutMapping("/{id}")
    public TimeRecordDto update(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me,
                                @PathVariable int id, @RequestBody TimeRecordDto dto) {
        TimeRecord old = loadOwn(me, id);
        TimeRecord t = dto.toModel();
        requireOwnEmployee(me, t.getEmployeeId()); // verhindert das "Verschieben" zu einem anderen Mitarbeiter
        // Alte Buchungen auf einem Projekt, dem man nicht mehr zugeordnet ist, dürfen weiter korrigiert werden –
        // nur ein Wechsel auf ein fremdes Projekt ist nicht erlaubt.
        if (t.getProjectId() != old.getProjectId()) {
            requireProjectOpen(me, t.getProjectId());
        }
        if (!service.update(id, t)) {
            throw notFound(id);
        }
        return TimeRecordDto.from(t);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        loadOwn(me, id); // Mitarbeiter: nur eigene Buchungen; fremde ergeben 404
        if (!service.delete(id)) {
            throw notFound(id);
        }
    }

    /** Lädt eine Buchung und prüft, ob der Benutzer sie sehen darf. */
    private TimeRecord loadOwn(User me, int id) {
        TimeRecord t = records.findById(id).orElseThrow(() -> notFound(id));
        if (!Access.isSelfOrAdmin(me, t.getEmployeeId())) {
            // Bewusst 404 statt 403: Mitarbeiter sollen nicht erfahren, welche IDs es gibt
            throw notFound(id);
        }
        return t;
    }

    private static void requireOwnEmployee(User me, int employeeId) {
        Access.requireSelfOrAdmin(me, employeeId, "Du kannst nur für dich selbst Zeit buchen");
    }

    /** Mitarbeiter dürfen nur auf offene oder ihnen zugeordnete Projekte buchen (Admins auf alle). */
    private void requireProjectOpen(User me, int projectId) {
        if (!me.isAdmin() && projects.exists(projectId) && !projects.isOpenFor(projectId, me.employeeId())) {
            throw new ForbiddenException("Du bist diesem Projekt nicht zugeordnet");
        }
    }

    private static NotFoundException notFound(int id) {
        return new NotFoundException("Zeitbuchung " + id + " existiert nicht");
    }
}
