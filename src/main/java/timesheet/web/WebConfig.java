package timesheet.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import timesheet.auth.AuthService;

/** Alle Pfade unter /api brauchen eine Anmeldung – außer Registrieren und Anmelden. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthService auth;

    public WebConfig(AuthService auth) {
        this.auth = auth;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AuthInterceptor(auth))
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/auth/register", "/api/auth/config");
    }
}
