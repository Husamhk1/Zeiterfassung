package timesheet.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import timesheet.model.Project;

/** Datenbankzugriff für Projekte und ihre Zuordnung zu Mitarbeitern. */
@Repository
public class ProjectDao {

    private static final RowMapper<Project> MAPPER = (rs, row) -> new Project(rs.getInt("project_id"),
            rs.getString("project_number"), rs.getString("project_name"), rs.getString("kunde_name"),
            rs.getString("description"));

    /** Projekt ist offen (keine Zuordnung) oder der Mitarbeiter ist zugeordnet. Parameter: Mitarbeiter-ID. */
    private static final String BOOKABLE = "(NOT EXISTS (SELECT 1 FROM project_members m WHERE m.project_id = p.project_id) "
            + "OR EXISTS (SELECT 1 FROM project_members m WHERE m.project_id = p.project_id AND m.employee_id = ?))";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public ProjectDao(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    public Project create(Project p) {
        try {
            p.setId(Inserts.insert(jdbc,
                    "INSERT INTO projects (project_number, project_name, kunde_name, description) VALUES (?, ?, ?, ?)",
                    p.getProjectNumber(), p.getProjectName(), p.getKundeName(), p.getDescription()));
            return p;
        } catch (DataAccessException ex) {
            throw new ConflictException("Es gibt bereits ein Projekt mit der Nummer " + p.getProjectNumber(), ex);
        }
    }

    public Optional<Project> findById(int id) {
        return jdbc.query("SELECT * FROM projects WHERE project_id = ?", MAPPER, id).stream().findFirst();
    }

    public List<Project> findAll() {
        return jdbc.query("SELECT * FROM projects ORDER BY project_number", MAPPER);
    }

    /** Ändert ein Projekt. Gibt {@code false} zurück, wenn es die ID nicht gibt. */
    public boolean update(int id, Project p) {
        try {
            boolean found = jdbc.update("UPDATE projects SET project_number = ?, project_name = ?, kunde_name = ?, "
                            + "description = ? WHERE project_id = ?",
                    p.getProjectNumber(), p.getProjectName(), p.getKundeName(), p.getDescription(), id) == 1;
            if (found) {
                p.setId(id);
            }
            return found;
        } catch (DataAccessException ex) {
            throw new ConflictException("Es gibt bereits ein Projekt mit der Nummer " + p.getProjectNumber(), ex);
        }
    }

    /** Löscht ein Projekt. Hat es noch Zeitbuchungen, lehnt die Datenbank das ab. */
    public boolean delete(int id) {
        try {
            return jdbc.update("DELETE FROM projects WHERE project_id = ?", id) == 1;
        } catch (DataAccessException ex) {
            throw new ConflictException("Projekt " + id + " kann nicht gelöscht werden, weil noch Zeitbuchungen vorhanden sind", ex);
        }
    }

    public boolean exists(int id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM projects WHERE project_id = ?", Integer.class, id) > 0;
    }

    // ---------- Zuordnung Projekt ↔ Mitarbeiter ----------

    /** Ein Projekt aus Sicht eines Mitarbeiters: darf er (noch) darauf buchen? */
    public record ProjectForEmployee(Project project, boolean bookable) {
    }

    /** IDs der Mitarbeiter, die dem Projekt zugeordnet sind. Leer = Projekt ist für alle offen. */
    public List<Integer> findMemberIds(int projectId) {
        return jdbc.query("SELECT employee_id FROM project_members WHERE project_id = ? ORDER BY employee_id",
                (rs, row) -> rs.getInt(1), projectId);
    }

    /** Zuordnungen aller Projekte auf einmal: Projekt-ID → Mitarbeiter-IDs (Projekte ohne Zuordnung fehlen). */
    public Map<Integer, List<Integer>> findAllMemberIds() {
        Map<Integer, List<Integer>> result = new HashMap<>();
        jdbc.query("SELECT project_id, employee_id FROM project_members ORDER BY project_id, employee_id",
                (rs, row) -> result.computeIfAbsent(rs.getInt(1), k -> new ArrayList<>()).add(rs.getInt(2)));
        return result;
    }

    /**
     * Ersetzt die Zuordnung eines Projekts komplett, in einer Transaktion: entweder alles oder nichts.
     * Eine leere Liste macht das Projekt wieder für alle offen. Vorhandene Buchungen bleiben erhalten.
     */
    public void setMembers(int projectId, Collection<Integer> employeeIds) {
        List<Object[]> rows = new LinkedHashSet<>(employeeIds).stream()
                .map(employeeId -> new Object[] {projectId, employeeId})
                .toList();
        try {
            tx.execute(status -> {
                jdbc.update("DELETE FROM project_members WHERE project_id = ?", projectId);
                if (!rows.isEmpty()) {
                    jdbc.batchUpdate("INSERT INTO project_members (project_id, employee_id) VALUES (?, ?)", rows);
                }
                return null;
            });
        } catch (DataAccessException ex) {
            throw new ConflictException("Zuordnung konnte nicht gespeichert werden (gibt es alle Mitarbeiter?)", ex);
        }
    }

    /** Darf der Mitarbeiter auf das Projekt buchen? Ja, wenn das Projekt offen ist oder er zugeordnet ist. */
    public boolean isOpenFor(int projectId, int employeeId) {
        return jdbc.queryForObject("SELECT " + BOOKABLE + " FROM projects p WHERE p.project_id = ?",
                Integer.class, employeeId, projectId) == 1;
    }

    /**
     * Projekte, die ein Mitarbeiter sehen darf: offene und ihm zugeordnete ({@code bookable = true})
     * sowie Projekte, auf die er früher gebucht hat, aber nicht mehr zugeordnet ist ({@code bookable = false}),
     * damit seine alten Buchungen weiter mit Projektnamen angezeigt werden.
     */
    public List<ProjectForEmployee> findVisibleFor(int employeeId) {
        String sql = "SELECT p.*, " + BOOKABLE + " AS bookable FROM projects p "
                + "WHERE " + BOOKABLE
                + "   OR EXISTS (SELECT 1 FROM time_records t WHERE t.project_id = p.project_id AND t.employee_id = ?) "
                + "ORDER BY p.project_number";
        return jdbc.query(sql, (rs, row) -> new ProjectForEmployee(MAPPER.mapRow(rs, row), rs.getInt("bookable") == 1),
                employeeId, employeeId, employeeId);
    }
}
