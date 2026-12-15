package timesheet.web;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import timesheet.dao.EmployeeDao;
import timesheet.model.Employee;
import timesheet.web.Dtos.EmployeeDto;

@RestController
@RequestMapping("/api/employees")
public class EmployeeController {

    private final EmployeeDao employees;

    public EmployeeController(EmployeeDao employees) {
        this.employees = employees;
    }

    @GetMapping
    public List<EmployeeDto> list() {
        return employees.findAll().stream().map(EmployeeDto::from).toList();
    }

    @GetMapping("/{id}")
    public EmployeeDto get(@PathVariable int id) {
        return employees.findById(id).map(EmployeeDto::from).orElseThrow(() -> notFound(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeDto create(@RequestBody EmployeeDto dto) {
        return EmployeeDto.from(employees.create(dto.toModel()));
    }

    @PutMapping("/{id}")
    public EmployeeDto update(@PathVariable int id, @RequestBody EmployeeDto dto) {
        Employee e = dto.toModel();
        if (!employees.update(id, e)) {
            throw notFound(id);
        }
        return EmployeeDto.from(e);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable int id) {
        if (!employees.delete(id)) {
            throw notFound(id);
        }
    }

    private static NotFoundException notFound(int id) {
        return new NotFoundException("Mitarbeiter " + id + " existiert nicht");
    }
}
