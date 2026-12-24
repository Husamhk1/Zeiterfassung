package timesheet.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import timesheet.auth.AuthService.Session;
import timesheet.auth.AuthService;
import timesheet.auth.User;
import timesheet.dao.EmployeeDao;
import timesheet.web.Dtos.EmployeeDto;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;
    private final EmployeeDao employees;

    public AuthController(AuthService auth, EmployeeDao employees) {
        this.auth = auth;
        this.employees = employees;
    }

    public record RegisterRequest(String firstName, String lastName, String email, String password, String adminCode) {
    }

    public record LoginRequest(String email, String password) {
    }

    public record PasswordChangeRequest(String oldPassword, String newPassword) {
    }

    /** Angemeldeter Benutzer inkl. Mitarbeiterdaten, wie ihn das Frontend braucht. */
    public record MeDto(int userId, String email, String role, EmployeeDto employee) {
    }

    public record LoginResponse(String token, String expiresAt, MeDto user) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse register(@RequestBody RegisterRequest req) {
        auth.register(req.firstName(), req.lastName(), req.email(), req.password(), req.adminCode());
        // Direkt anmelden, damit man nach der Registrierung gleich loslegen kann
        return toResponse(auth.login(req.email(), req.password()));
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest req) {
        return toResponse(auth.login(req.email(), req.password()));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        auth.logout(AuthInterceptor.bearerToken(request));
    }

    @GetMapping("/me")
    public MeDto me(@RequestAttribute(AuthInterceptor.CURRENT_USER) User user) {
        return toMe(user);
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@RequestAttribute(AuthInterceptor.CURRENT_USER) User user,
                               @RequestBody PasswordChangeRequest req, HttpServletRequest request) {
        // Alle anderen Sitzungen werden abgemeldet, diese bleibt angemeldet
        auth.changePassword(user, req.oldPassword(), req.newPassword(), AuthInterceptor.bearerToken(request));
    }

    @GetMapping("/config")
    public Map<String, Integer> config() {
        return Map.of("minPasswordLength", AuthService.MIN_PASSWORD_LENGTH);
    }

    private LoginResponse toResponse(Session s) {
        return new LoginResponse(s.token(), s.expiresAt().toString(), toMe(s.user()));
    }

    private MeDto toMe(User user) {
        EmployeeDto employee = employees.findById(user.employeeId()).map(EmployeeDto::from).orElse(null);
        return new MeDto(user.id(), user.email(), user.role().name(), employee);
    }
}
