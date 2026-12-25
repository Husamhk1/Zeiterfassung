package timesheet.db;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Verwaltet die Verbindung zur SQLite-Datenbank.
 *
 * <p>Der Pfad ist nicht mehr fest im Code. Reihenfolge:
 * <ol>
 *   <li>System-Property {@code zeiterfassung.db} (z. B. {@code -Dzeiterfassung.db=C:\daten\zeit.db})</li>
 *   <li>Umgebungsvariable {@code ZEITERFASSUNG_DB}</li>
 *   <li>Standard: {@code databank/zeiterfassung.db} relativ zum Arbeitsverzeichnis</li>
 * </ol>
 */
public class Database {

    private static final Logger LOGGER = LoggerFactory.getLogger(Database.class);
    public static final String DEFAULT_PATH = "databank/zeiterfassung.db";

    private final String url;

    public Database(Path file) {
        Path absolute = file.toAbsolutePath();
        try {
            if (absolute.getParent() != null) {
                Files.createDirectories(absolute.getParent());
            }
        } catch (IOException e) {
            throw new DataAccessException("Ordner für die Datenbank konnte nicht angelegt werden: " + absolute, e);
        }
        this.url = "jdbc:sqlite:" + absolute;
    }

    /** Erstellt die Datenbank anhand der Konfiguration (Property, Umgebungsvariable oder Standardpfad). */
    public static Database fromConfiguration() {
        String path = System.getProperty("zeiterfassung.db");
        if (path == null || path.isBlank()) {
            path = System.getenv("ZEITERFASSUNG_DB");
        }
        if (path == null || path.isBlank()) {
            path = DEFAULT_PATH;
        }
        return new Database(Paths.get(path));
    }

    /**
     * Öffnet eine neue Verbindung. Der Aufrufer muss sie schließen (try-with-resources).
     * Fremdschlüssel werden bei jeder Verbindung aktiviert, da SQLite sie sonst ignoriert.
     */
    public Connection getConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(url);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON");
        }
        return conn;
    }

    /** Legt alle Tabellen an, falls sie noch nicht existieren. */
    public void initSchema() {
        String script = readSchema();
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            for (String sql : script.split(";")) {
                String cleaned = stripComments(sql);
                if (!cleaned.isBlank()) {
                    stmt.execute(cleaned);
                }
            }
            migrate(conn);
            LOGGER.info("Datenbank bereit: {}", url);
        } catch (SQLException e) {
            throw new DataAccessException("Schema konnte nicht angelegt werden", e);
        }
    }

    /**
     * Ergänzt Spalten, die nach dem ersten Anlegen einer Datenbank dazugekommen sind.
     * CREATE TABLE IF NOT EXISTS ändert bestehende Tabellen nicht, deshalb hier mit ALTER TABLE.
     */
    private static void migrate(Connection conn) throws SQLException {
        addColumnIfMissing(conn, "projects", "kunde_name", "TEXT");
    }

    private static void addColumnIfMissing(Connection conn, String table, String column, String type)
            throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
            LOGGER.info("Spalte {}.{} ergänzt", table, column);
        }
    }

    public String getUrl() {
        return url;
    }

    private static String readSchema() {
        try (InputStream in = Database.class.getResourceAsStream("/schema.sql")) {
            if (in == null) {
                throw new DataAccessException("schema.sql nicht gefunden");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataAccessException("schema.sql konnte nicht gelesen werden", e);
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
