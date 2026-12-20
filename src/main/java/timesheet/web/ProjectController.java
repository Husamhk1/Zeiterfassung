package timesheet.web;

import java.util.List;
import java.util.Map;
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
import timesheet.auth.ForbiddenException;
import timesheet.auth.User;
import timesheet.dao.EmployeeDao;
import timesheet.dao.ProjectDao;
import timesheet.model.Project;
import timesheet.web.Dtos.MembersRequest;
import timesheet.web.Dtos.ProjectDto;

/**
 * Projekte. Anlegen dürfen alle. Bearbeiten, Löschen und Zuordnen dürfen nur Admins.
 * Admins sehen alle Projekte inkl. Zuordnung; Mitarbeiter sehen offene und ihnen zugeordnete Projekte
 * (plus Projekte mit eigenen alten Buchungen).
 */
@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectDao projects;
    private final EmployeeDao employees;

    public ProjectController(ProjectDao projects, EmployeeDao employees) {
        this.projects = projects;
        this.employees = employees;
    }

    @GetMapping
    public List<ProjectDto> list(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me) {
        if (me.isAdmin()) {
            Map<Integer, List<Integer>> members = projects.findAllMemberIds();
            return projects.findAll().stream()
                    .map(p -> ProjectDto.from(p, members.getOrDefault(p.getId(), List.of()), true))
                    .toList();
        }
        return projects.findVisibleFor(me.employeeId()).stream()
                .map(v -> ProjectDto.from(v.project(), null, v.bookable()))
                .toList();
    }

    @GetMapping("/{id}")
    public ProjectDto get(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        if (me.isAdmin()) {
            Project p = projects.findById(id).orElseThrow(() -> notFound(id));
            return ProjectDto.from(p, projects.findMemberIds(id), true);
        }
        return projects.findVisibleFor(me.employeeId()).stream()
                .filter(v -> v.project().getId() == id)
                .findFirst()
                .map(v -> ProjectDto.from(v.project(), null, v.bookable()))
                .orElseThrow(() -> notFound(id));
    }

    /** Projekte anlegen dürfen alle angemeldeten Benutzer. Neue Projekte sind zunächst für alle offen. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectDto create(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @RequestBody ProjectDto dto) {
        Project p = projects.create(dto.toModel());
        return ProjectDto.from(p, List.of(), true);
    }

    @PutMapping("/{id}")
    public ProjectDto update(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id,
                             @RequestBody ProjectDto dto) {
        ForbiddenException.requireAdmin(me);
        Project p = dto.toModel();
        if (!projects.update(id, p)) {
            throw notFound(id);
        }
        return ProjectDto.from(p, projects.findMemberIds(id), true);
    }

    /**
     * Legt fest, welche Mitarbeiter auf das Projekt buchen dürfen.
     * Body: {@code {"employeeIds": [1, 4]}} – leere Liste = Projekt für alle offen.
     * Vorhandene Buchungen bleiben immer erhalten.
     */
    @PutMapping("/{id}/members")
    public ProjectDto setMembers(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id,
                                 @RequestBody MembersRequest req) {
        ForbiddenException.requireAdmin(me);
        Project p = projects.findById(id).orElseThrow(() -> notFound(id));
        List<Integer> ids = req == null || req.employeeIds() == null ? List.of() : req.employeeIds();
        for (Integer employeeId : ids) {
            if (employeeId == null || !employees.exists(employeeId)) {
                throw new IllegalArgumentException("Mitarbeiter " + employeeId + " existiert nicht");
            }
        }
        projects.setMembers(id, ids);
        return ProjectDto.from(p, projects.findMemberIds(id), true);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        ForbiddenException.requireAdmin(me);
        if (!projects.delete(id)) {
            throw notFound(id);
        }
    }

    private static NotFoundException notFound(int id) {
        return new NotFoundException("Projekt " + id + " existiert nicht");
    }
}
