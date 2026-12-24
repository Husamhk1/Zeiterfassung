package timesheet.db;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * SQLite-Datenbank: Verbindung ({@link DataSource}) und Schema.
 * Wird von {@link DatabaseConfig} für die App benutzt und von den Tests direkt.
 */
public final class Database {

    private static final Logger LOGGER = LoggerFactory.getLogger(Database.class);
    public static final String DEFAULT_PATH = "databank/zeiterfassung.db";

    private Database() {
    }

    /**
     * Verbindung zur SQLite-Datei. Legt den Ordner an, falls er fehlt.
     * {@code foreign_keys}: SQLite prüft Fremdschlüssel nur, wenn das pro Verbindung eingeschaltet ist.
     * {@code busy_timeout}: Ist die Datei gerade gesperrt, bis zu 5 s warten statt sofort Fehler.
     */
    public static DataSource dataSource(Path file) {
        Path absolute = file.toAbsolutePath();
        try {
            if (absolute.getParent() != null) {
                Files.createDirectories(absolute.getParent());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Ordner für die Datenbank konnte nicht angelegt werden: " + absolute, e);
        }
        Properties props = new Properties();
        props.setProperty("foreign_keys", "true");
        props.setProperty("busy_timeout", "5000");
        DriverManagerDataSource ds = new DriverManagerDataSource("jdbc:sqlite:" + absolute);
        ds.setConnectionProperties(props);
        LOGGER.info("Datenbank: {}", absolute);
        return ds;
    }

    /** Legt fehlende Tabellen aus {@code schema.sql} an und bringt ältere Datenbanken auf den neuen Stand. */
    public static void initSchema(JdbcTemplate jdbc) {
        for (String sql : readSchema().split(";")) {
            String cleaned = stripComments(sql);
            if (!cleaned.isBlank()) {
                jdbc.execute(cleaned);
            }
        }
        migrate(jdbc);
    }

    /**
     * Änderungen an bestehenden Datenbanken. {@code CREATE TABLE IF NOT EXISTS} ändert vorhandene Tabellen
     * nicht – neue Spalten deshalb hier zusätzlich eintragen (und in schema.sql).
     */
    private static void migrate(JdbcTemplate jdbc) {
        addColumnIfMissing(jdbc, "projects", "kunde_name", "TEXT");
        // Tabelle für Abwesenheiten wurde nie benutzt und ist entfallen
        jdbc.execute("DROP TABLE IF EXISTS absences");
    }

    private static void addColumnIfMissing(JdbcTemplate jdbc, String table, String column, String type) {
        boolean exists = !jdbc.query("SELECT name FROM pragma_table_info(?) WHERE name = ?",
                (rs, row) -> rs.getString(1), table, column).isEmpty();
        if (!exists) {
            jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
            LOGGER.info("Spalte {}.{} ergänzt", table, column);
        }
    }

    private static String readSchema() {
        try (InputStream in = Database.class.getResourceAsStream("/schema.sql")) {
            if (in == null) {
                throw new IllegalStateException("schema.sql nicht gefunden");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("schema.sql konnte nicht gelesen werden", e);
        }
    }

    private static String stripComments(String sql) {
        StringBuilder sb = new StringBuilder();
        for (String line : sql.split("\\R")) {
            if (!line.trim().startsWith("--")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString().trim();
    }
}
