package timesheet;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Startet die Zeiterfassung als Web-Anwendung.
 * REST-API unter http://localhost:8080/api, die React-Oberfläche unter http://localhost:8080/.
 *
 * <p>Spring findet alle Bausteine selbst über ihre Annotationen:
 * {@code @Repository} (dao), {@code @Service} (service, auth), {@code @RestController} (web)
 * und {@code @Configuration} (db.DatabaseConfig, web.WebConfig).
 */
@SpringBootApplication
public class ZeiterfassungApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZeiterfassungApplication.class, args);
    }
}
