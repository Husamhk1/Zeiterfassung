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
import timesheet.auth.ForbiddenException;
import timesheet.auth.User;
import timesheet.dao.ProjectDao;
import timesheet.model.Project;
import timesheet.web.Dtos.ProjectDto;

/** Projekte sehen alle angemeldeten Benutzer, ändern dürfen nur Admins. */
@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectDao projects;

    public ProjectController(ProjectDao projects) {
        this.projects = projects;
    }

    @GetMapping
    public List<ProjectDto> list() {
        return projects.findAll().stream().map(ProjectDto::from).toList();
    }

    @GetMapping("/{id}")
    public ProjectDto get(@PathVariable int id) {
        return projects.findById(id).map(ProjectDto::from).orElseThrow(() -> notFound(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectDto create(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @RequestBody ProjectDto dto) {
        ForbiddenException.requireAdmin(me);
        return ProjectDto.from(projects.create(dto.toModel()));
    }

    @PutMapping("/{id}")
    public ProjectDto update(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id, @RequestBody ProjectDto dto) {
        ForbiddenException.requireAdmin(me);
        Project p = dto.toModel();
        if (!projects.update(id, p)) {
            throw notFound(id);
        }
        return ProjectDto.from(p);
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
