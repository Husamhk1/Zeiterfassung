package timesheet.web;

import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import timesheet.dao.TimeRecordDao;
import timesheet.model.TimeRecord;
import timesheet.web.Dtos.TimeRecordDto;

@RestController
@RequestMapping("/api/time-records")
public class TimeRecordController {

    private final TimeRecordDao records;

    public TimeRecordController(TimeRecordDao records) {
        this.records = records;
    }

    /**
     * Alle Filter optional, z. B. {@code /api/time-records?employeeId=1&from=2026-12-01&to=2026-12-31}.
     */
    @GetMapping
    public List<TimeRecordDto> list(@RequestParam(required = false) Integer employeeId,
                                    @RequestParam(required = false) Integer projectId,
                                    @RequestParam(required = false) String from,
                                    @RequestParam(required = false) String to) {
        LocalDate fromDate = from == null || from.isBlank() ? null : Dtos.parseDate(from);
        LocalDate toDate = to == null || to.isBlank() ? null : Dtos.parseDate(to);
        return records.find(employeeId, projectId, fromDate, toDate).stream().map(TimeRecordDto::from).toList();
    }

    @GetMapping("/{id}")
    public TimeRecordDto get(@PathVariable int id) {
        return records.findById(id).map(TimeRecordDto::from).orElseThrow(() -> notFound(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TimeRecordDto create(@RequestBody TimeRecordDto dto) {
        return TimeRecordDto.from(records.create(dto.toModel()));
    }

    @PutMapping("/{id}")
    public TimeRecordDto update(@PathVariable int id, @RequestBody TimeRecordDto dto) {
        TimeRecord t = dto.toModel();
        if (!records.update(id, t)) {
            throw notFound(id);
        }
        return TimeRecordDto.from(t);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable int id) {
        if (!records.delete(id)) {
            throw notFound(id);
        }
    }

    private static NotFoundException notFound(int id) {
        return new NotFoundException("Zeitbuchung " + id + " existiert nicht");
    }
}
