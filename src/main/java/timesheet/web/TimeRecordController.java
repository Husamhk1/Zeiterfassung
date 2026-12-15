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
import timesheet.auth.ForbiddenException;
import timesheet.auth.User;
import timesheet.dao.TimeRecordDao;
import timesheet.model.TimeRecord;
import timesheet.web.Dtos.TimeRecordDto;

/**
 * Zeitbuchungen. Admins dürfen alles; Mitarbeiter sehen, buchen, ändern und löschen
 * ausschließlich ihre eigenen Buchungen.
 */
@RestController
@RequestMapping("/api/time-records")
public class TimeRecordController {

    private final TimeRecordDao records;

    public TimeRecordController(TimeRecordDao records) {
        this.records = records;
    }

    /**
     * Alle Filter optional, z. B. {@code /api/time-records?employeeId=1&from=2026-12-01&to=2026-12-31}.
     * Für Mitarbeiter wird {@code employeeId} immer auf die eigene ID gesetzt.
     */
    @GetMapping
    public List<TimeRecordDto> list(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me,
                                    @RequestParam(required = false) Integer employeeId,
                                    @RequestParam(required = false) Integer projectId,
                                    @RequestParam(required = false) String from,
                                    @RequestParam(required = false) String to) {
        if (!me.isAdmin()) {
            if (employeeId != null && employeeId != me.employeeId()) {
                throw new ForbiddenException("Kein Zugriff auf Buchungen anderer Mitarbeiter");
            }
            employeeId = me.employeeId();
        }
        LocalDate fromDate = from == null || from.isBlank() ? null : Dtos.parseDate(from);
        LocalDate toDate = to == null || to.isBlank() ? null : Dtos.parseDate(to);
        return records.find(employeeId, projectId, fromDate, toDate).stream().map(TimeRecordDto::from).toList();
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
        return TimeRecordDto.from(records.create(t));
    }

    @PutMapping("/{id}")
    public TimeRecordDto update(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me,
                                @PathVariable int id, @RequestBody TimeRecordDto dto) {
        loadOwn(me, id);
        TimeRecord t = dto.toModel();
        requireOwnEmployee(me, t.getEmployeeId()); // verhindert das "Verschieben" zu einem anderen Mitarbeiter
        if (!records.update(id, t)) {
            throw notFound(id);
        }
        return TimeRecordDto.from(t);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        loadOwn(me, id);
        if (!records.delete(id)) {
            throw notFound(id);
        }
    }

    /** Lädt eine Buchung und prüft, ob der Benutzer sie sehen darf. */
    private TimeRecord loadOwn(User me, int id) {
        TimeRecord t = records.findById(id).orElseThrow(() -> notFound(id));
        if (!me.isAdmin() && t.getEmployeeId() != me.employeeId()) {
            // Bewusst 404 statt 403: Mitarbeiter sollen nicht erfahren, welche IDs es gibt
            throw notFound(id);
        }
        return t;
    }

    private static void requireOwnEmployee(User me, int employeeId) {
        if (!me.isAdmin() && employeeId != me.employeeId()) {
            throw new ForbiddenException("Du kannst nur für dich selbst Zeit buchen");
        }
    }

    private static NotFoundException notFound(int id) {
        return new NotFoundException("Zeitbuchung " + id + " existiert nicht");
    }
}
