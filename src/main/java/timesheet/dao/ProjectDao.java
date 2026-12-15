package timesheet.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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
        String sql = "INSERT INTO projects (project_number, project_name, description) VALUES (?, ?, ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, p.getProjectNumber());
            ps.setString(2, p.getProjectName());
            ps.setString(3, p.getDescription());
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
        String sql = "UPDATE projects SET project_number = ?, project_name = ?, description = ? WHERE project_id = ?";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, p.getProjectNumber());
            ps.setString(2, p.getProjectName());
            ps.setString(3, p.getDescription());
            ps.setInt(4, id);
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

    public boolean exists(int id) {
        return findById(id).isPresent();
    }

    private static Project map(ResultSet rs) throws SQLException {
        return new Project(rs.getInt("project_id"), rs.getString("project_number"),
                rs.getString("project_name"), rs.getString("description"));
    }
}
