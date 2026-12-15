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

    public boolean exists(int id) {
        return findById(id).isPresent();
    }

    private static Project map(ResultSet rs) throws SQLException {
        return new Project(rs.getInt("project_id"), rs.getString("project_number"),
                rs.getString("project_name"), rs.getString("description"));
    }
}
