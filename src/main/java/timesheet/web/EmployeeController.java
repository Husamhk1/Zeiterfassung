package timesheet.web;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import timesheet.auth.Access;
import timesheet.auth.User;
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

    /** Admins sehen alle Mitarbeiter, Mitarbeiter nur sich selbst. */
    @GetMapping
    public List<EmployeeDto> list(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me) {
        return employees.findAll().stream()
                .filter(e -> Access.isSelfOrAdmin(me, e.getId()))
                .map(EmployeeDto::from).toList();
    }

    @GetMapping("/{id}")
    public EmployeeDto get(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        Access.requireSelfOrAdmin(me, id, "Kein Zugriff auf andere Mitarbeiter");
        return employees.findById(id).map(EmployeeDto::from).orElseThrow(() -> notFound(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeDto create(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @RequestBody EmployeeDto dto) {
        Access.requireAdmin(me);
        return EmployeeDto.from(employees.create(dto.toModel()));
    }

    @PutMapping("/{id}")
    public EmployeeDto update(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id, @RequestBody EmployeeDto dto) {
        Access.requireAdmin(me);
        Employee e = dto.toModel();
        if (!employees.update(id, e)) {
            throw notFound(id);
        }
        return EmployeeDto.from(e);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        Access.requireAdmin(me);
        if (!employees.delete(id)) {
            throw notFound(id);
        }
    }

    private static NotFoundException notFound(int id) {
        return new NotFoundException("Mitarbeiter " + id + " existiert nicht");
    }
}
