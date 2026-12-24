package timesheet.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import timesheet.db.DataAccessException;
import timesheet.db.Database;
import timesheet.model.Project;

/** Datenbankzugriff für Projekte. */
public class ProjectDao {

    private final Database db;

    public ProjectDao(Database db) {
        this.db = db;
    }

    public Project create(Project p) {
        String sql = "INSERT INTO projects (project_number, project_name, kunde_name, description) VALUES (?, ?, ?, ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, p.getProjectNumber());
            ps.setString(2, p.getProjectName());
            ps.setString(3, p.getKundeName());
            ps.setString(4, p.getDescription());
            ps.executeUpdate();
            p.setId(DaoUtil.generatedId(ps));
            return p;
        } catch (SQLException ex) {
            throw new DataAccessException("Projekt konnte nicht gespeichert werden (Nummer schon vorhanden?): "
                    + p.getProjectNumber(), ex);
        }
    }

    public Optional<Project> findById(int id) {
        String sql = "SELECT * FROM projects WHERE project_id = ?";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Projekt " + id + " konnte nicht gelesen werden", ex);
        }
    }

    public List<Project> findAll() {
        String sql = "SELECT * FROM projects ORDER BY project_number";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Project> result = new ArrayList<>();
            while (rs.next()) {
                result.add(map(rs));
            }
            return result;
        } catch (SQLException ex) {
            throw new DataAccessException("Projekte konnten nicht gelesen werden", ex);
        }
    }

    /** Ändert ein Projekt. Gibt {@code false} zurück, wenn es die ID nicht gibt. */
    public boolean update(int id, Project p) {
        String sql = "UPDATE projects SET project_number = ?, project_name = ?, kunde_name = ?, description = ? WHERE project_id = ?";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, p.getProjectNumber());
            ps.setString(2, p.getProjectName());
            ps.setString(3, p.getKundeName());
            ps.setString(4, p.getDescription());
            ps.setInt(5, id);
            boolean found = ps.executeUpdate() == 1;
            if (found) {
                p.setId(id);
            }
            return found;
        } catch (SQLException ex) {
            throw new DataAccessException("Projekt konnte nicht geändert werden (Nummer schon vorhanden?): "
                    + p.getProjectNumber(), ex);
        }
    }

    /** Löscht ein Projekt. Hat es noch Zeitbuchungen, wird das Löschen abgelehnt. */
    public boolean delete(int id) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM projects WHERE project_id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new DataAccessException("Projekt " + id
                    + " kann nicht gelöscht werden, weil noch Zeitbuchungen vorhanden sind", ex);
        }
    }

    // ---------- Zuordnung Projekt ↔ Mitarbeiter ----------

    /** Ein Projekt aus Sicht eines Mitarbeiters: darf er (noch) darauf buchen? */
    public record ProjectForEmployee(Project project, boolean bookable) {
    }

    /** IDs der Mitarbeiter, die dem Projekt zugeordnet sind. Leer = Projekt ist für alle offen. */
    public List<Integer> findMemberIds(int projectId) {
        String sql = "SELECT employee_id FROM project_members WHERE project_id = ? ORDER BY employee_id";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Integer> ids = new ArrayList<>();
                while (rs.next()) {
                    ids.add(rs.getInt(1));
                }
                return ids;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Zuordnung von Projekt " + projectId + " konnte nicht gelesen werden", ex);
        }
    }

    /** Zuordnungen aller Projekte auf einmal: Projekt-ID → Mitarbeiter-IDs (Projekte ohne Zuordnung fehlen). */
    public Map<Integer, List<Integer>> findAllMemberIds() {
        String sql = "SELECT project_id, employee_id FROM project_members ORDER BY project_id, employee_id";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            Map<Integer, List<Integer>> result = new HashMap<>();
            while (rs.next()) {
                result.computeIfAbsent(rs.getInt(1), k -> new ArrayList<>()).add(rs.getInt(2));
            }
            return result;
        } catch (SQLException ex) {
            throw new DataAccessException("Projekt-Zuordnungen konnten nicht gelesen werden", ex);
        }
    }

    /**
     * Ersetzt die Zuordnung eines Projekts komplett (in einer Transaktion).
     * Eine leere Liste macht das Projekt wieder für alle offen.
     * Bereits vorhandene Buchungen bleiben in jedem Fall erhalten.
     */
    public void setMembers(int projectId, Collection<Integer> employeeIds) {
        Set<Integer> unique = new LinkedHashSet<>(employeeIds);
        try (Connection conn = db.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM project_members WHERE project_id = ?");
                 PreparedStatement ins = conn.prepareStatement(
                         "INSERT INTO project_members (project_id, employee_id) VALUES (?, ?)")) {
                del.setInt(1, projectId);
                del.executeUpdate();
                for (Integer employeeId : unique) {
                    ins.setInt(1, projectId);
                    ins.setInt(2, employeeId);
                    ins.addBatch();
                }
                ins.executeBatch();
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Zuordnung konnte nicht gespeichert werden (gibt es alle Mitarbeiter?)", ex);
        }
    }

    /** Darf der Mitarbeiter auf das Projekt buchen? Ja, wenn das Projekt offen ist oder er zugeordnet ist. */
    public boolean isOpenFor(int projectId, int employeeId) {
        String sql = "SELECT NOT EXISTS (SELECT 1 FROM project_members WHERE project_id = ?) "
                + "OR EXISTS (SELECT 1 FROM project_members WHERE project_id = ? AND employee_id = ?)";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, projectId);
            ps.setInt(2, projectId);
            ps.setInt(3, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) == 1;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Projekt-Zuordnung konnte nicht geprüft werden", ex);
        }
    }

    /**
     * Projekte, die ein Mitarbeiter sehen darf: alle offenen und ihm zugeordneten ({@code bookable = true})
     * sowie Projekte, auf die er früher gebucht hat, aber nicht mehr zugeordnet ist ({@code bookable = false}),
     * damit seine alten Buchungen weiter mit Projektnamen angezeigt werden.
     */
    public List<ProjectForEmployee> findVisibleFor(int employeeId) {
        String sql = "SELECT p.*, "
                + "  (NOT EXISTS (SELECT 1 FROM project_members m WHERE m.project_id = p.project_id) "
                + "   OR EXISTS (SELECT 1 FROM project_members m WHERE m.project_id = p.project_id AND m.employee_id = ?)) AS bookable "
                + "FROM projects p "
                + "WHERE NOT EXISTS (SELECT 1 FROM project_members m WHERE m.project_id = p.project_id) "
                + "   OR EXISTS (SELECT 1 FROM project_members m WHERE m.project_id = p.project_id AND m.employee_id = ?) "
                + "   OR EXISTS (SELECT 1 FROM time_records t WHERE t.project_id = p.project_id AND t.employee_id = ?) "
                + "ORDER BY p.project_number";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, employeeId);
            ps.setInt(2, employeeId);
            ps.setInt(3, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                List<ProjectForEmployee> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new ProjectForEmployee(map(rs), rs.getInt("bookable") == 1));
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Projekte konnten nicht gelesen werden", ex);
        }
    }

    public boolean exists(int id) {
        return findById(id).isPresent();
    }

    private static Project map(ResultSet rs) throws SQLException {
        return new Project(rs.getInt("project_id"), rs.getString("project_number"),
                rs.getString("project_name"), rs.getString("kunde_name"), rs.getString("description"));
    }
}
