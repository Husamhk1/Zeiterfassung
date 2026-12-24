package timesheet.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import timesheet.auth.AuthService;
import timesheet.auth.UnauthorizedException;
import timesheet.auth.User;

/**
 * Prüft bei jeder API-Anfrage das Token im Header {@code Authorization: Bearer <token>}
 * und legt den angemeldeten Benutzer als Request-Attribut {@value #CURRENT_USER} ab.
 * Registrieren und Anmelden sind ohne Token erlaubt (siehe {@link WebConfig}).
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String CURRENT_USER = "currentUser";

    private final AuthService auth;

    public AuthInterceptor(AuthService auth) {
        this.auth = auth;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        User user = auth.authenticate(bearerToken(request))
                .orElseThrow(() -> new UnauthorizedException("Bitte anmelden"));
        request.setAttribute(CURRENT_USER, user);
        return true;
    }

    static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return header.substring(7).trim();
        }
        return null;
    }
}
