package timesheet.web;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import timesheet.auth.AuthService;
import timesheet.auth.ForbiddenException;
import timesheet.auth.Role;
import timesheet.auth.User;
import timesheet.dao.RoleRequestDao;
import timesheet.dao.RoleRequestDao.RoleRequest;
import timesheet.dao.RoleRequestDao.Status;
import timesheet.dao.UserDao;

/**
 * Anfragen nach Admin-Rechten – nur innerhalb der App, ohne E-Mail/SMS.
 * <ul>
 *   <li>Mitarbeiter: Anfrage stellen, eigene Anfrage ansehen, offene Anfrage zurückziehen.</li>
 *   <li>Admins: offene Anfragen sehen, genehmigen (nur mit Admin-Code) oder ablehnen.</li>
 * </ul>
 * Der Admin-Code wird dabei nie an den Mitarbeiter weitergegeben.
 */
@RestController
@RequestMapping("/api/role-requests")
public class RoleRequestController {

    private static final int MAX_REASON_LENGTH = 500;

    private final RoleRequestDao requests;
    private final UserDao users;
    private final AuthService auth;

    public RoleRequestController(RoleRequestDao requests, UserDao users, AuthService auth) {
        this.requests = requests;
        this.users = users;
        this.auth = auth;
    }

    public record RequestDto(int id, int userId, String email, String name, String reason, String status,
                             String createdAt, String decidedAt) {
        static RequestDto from(RoleRequest r) {
            return new RequestDto(r.id(), r.userId(), r.email(), r.firstName() + " " + r.lastName(), r.reason(),
                    r.status().name(), r.createdAt().toString(), r.decidedAt() == null ? null : r.decidedAt().toString());
        }
    }

    public record CreateRequest(String reason) {
    }

    public record ApproveRequest(String adminCode) {
    }

    // ---------- Mitarbeiter ----------

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RequestDto create(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me,
                             @RequestBody(required = false) CreateRequest body) {
        if (me.isAdmin()) {
            throw new IllegalArgumentException("Du bist bereits Admin");
        }
        String reason = body == null || body.reason() == null ? null : body.reason().trim();
        if (reason != null && reason.isEmpty()) {
            reason = null;
        }
        if (reason != null && reason.length() > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("Die Begründung darf höchstens " + MAX_REASON_LENGTH + " Zeichen lang sein");
        }
        return RequestDto.from(requests.create(me.id(), reason));
    }

    /** Neueste eigene Anfrage, oder {@code {}} wenn es noch keine gibt. */
    @GetMapping("/mine")
    public Object mine(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me) {
        return requests.findLatestByUser(me.id()).<Object>map(RequestDto::from).orElse(Map.of());
    }

    @DeleteMapping("/mine")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me) {
        RoleRequest latest = requests.findLatestByUser(me.id())
                .filter(r -> r.status() == Status.PENDING)
                .orElseThrow(() -> new NotFoundException("Du hast keine offene Anfrage"));
        requests.decide(latest.id(), Status.WITHDRAWN, null);
    }

    // ---------- Admins ----------

    @GetMapping
    public List<RequestDto> pending(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me) {
        ForbiddenException.requireAdmin(me);
        return requests.findPending().stream().map(RequestDto::from).toList();
    }

    /** Genehmigen = Rolle auf Admin setzen. Wie jede Rollenänderung nur mit Admin-Code. */
    @PostMapping("/{id}/approve")
    public RequestDto approve(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id,
                              @RequestBody(required = false) ApproveRequest body) {
        ForbiddenException.requireAdmin(me);
        RoleRequest request = loadPending(id);
        auth.verifyAdminCode(me, body == null ? null : body.adminCode());
        if (!requests.decide(id, Status.APPROVED, me.id())) {
            throw new IllegalArgumentException("Die Anfrage wurde bereits bearbeitet");
        }
        users.updateRole(request.userId(), Role.ADMIN);
        return RequestDto.from(requests.findById(id).orElseThrow());
    }

    @PostMapping("/{id}/reject")
    public RequestDto reject(@RequestAttribute(AuthInterceptor.CURRENT_USER) User me, @PathVariable int id) {
        ForbiddenException.requireAdmin(me);
        loadPending(id);
        if (!requests.decide(id, Status.REJECTED, me.id())) {
            throw new IllegalArgumentException("Die Anfrage wurde bereits bearbeitet");
        }
        return RequestDto.from(requests.findById(id).orElseThrow());
    }

    private RoleRequest loadPending(int id) {
        RoleRequest r = requests.findById(id).orElseThrow(() -> new NotFoundException("Anfrage " + id + " existiert nicht"));
        if (r.status() != Status.PENDING) {
            throw new IllegalArgumentException("Die Anfrage wurde bereits bearbeitet");
        }
        return r;
    }
}
