package timesheet.web;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import timesheet.auth.Access;
import timesheet.auth.AuthService;
import timesheet.auth.ForbiddenException;
import timesheet.auth.Role;
import timesheet.auth.User;
import timesheet.dao.UserDao;

/**
 * Benutzerverwaltung. Konten auflisten und löschen: nur Admins.
 * Rollen ändern: nur mit dem Admin-Code (bei jeder Änderung). Admins können so jede Rolle ändern,
 * Mitarbeiter ihre eigene – z. B. um mit dem Code selbst Admin zu werden.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserDao users;
    private final AuthService auth;

    public UserController(UserDao users, AuthService auth) {
        this.users = users;
        this.auth = auth;
    }

    public record UserDto(int id, String email, String role, int employeeId) {
        static UserDto from(User u) {
            return new UserDto(u.id(), u.email(), u.role().name(), u.employeeId());
        }
    }

    /** Neue Rolle plus Admin-Code, z. B. {@code {"role":"ADMIN","adminCode":"..."}}. */
    public record RoleRequest(String role, String adminCode) {
    }

    @GetMapping
    public List<UserDto> list(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me) {
        Access.requireAdmin(me);
        return users.findAll().stream().map(UserDto::from).toList();
    }

    @PutMapping("/{id}/role")
    public UserDto changeRole(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me,
                              @PathVariable int id, @RequestBody RoleRequest req) {
        if (!me.isAdmin() && me.id() != id) {
            throw new ForbiddenException("Ohne Admin-Rechte kannst du mit dem Code nur deine eigene Rolle ändern");
        }
        auth.verifyAdminCode(me, req.adminCode()); // bei jeder Änderung, auch für Admins
        Role role;
        try {
            role = Role.valueOf(String.valueOf(req.role()).toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unbekannte Rolle: " + req.role());
        }
        User target = users.findById(id).orElseThrow(() -> new NotFoundException("Konto " + id + " existiert nicht"));
        if (target.isAdmin() && role != Role.ADMIN && users.countAdmins() <= 1) {
            throw new IllegalArgumentException("Der letzte Admin kann nicht herabgestuft werden");
        }
        users.updateRole(id, role);
        return UserDto.from(users.findById(id).orElseThrow());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        Access.requireAdmin(me);
        if (me.id() == id) {
            throw new IllegalArgumentException("Das eigene Konto kann nicht gelöscht werden");
        }
        User target = users.findById(id).orElseThrow(() -> new NotFoundException("Konto " + id + " existiert nicht"));
        if (target.isAdmin() && users.countAdmins() <= 1) {
            throw new IllegalArgumentException("Der letzte Admin kann nicht gelöscht werden");
        }
        users.delete(id);
    }
}
