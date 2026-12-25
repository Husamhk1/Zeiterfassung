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
import timesheet.model.Employee;

/** Datenbankzugriff für Mitarbeiter. */
public class EmployeeDao {

    private final Database db;

    public EmployeeDao(Database db) {
        this.db = db;
    }

    /** Speichert einen neuen Mitarbeiter und setzt dessen ID. */
    public Employee create(Employee e) {
        String sql = "INSERT INTO employees (first_name, last_name, email, position) VALUES (?, ?, ?, ?)";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, e.getFirstName());
            ps.setString(2, e.getLastName());
            ps.setString(3, e.getEmail());
            ps.setString(4, e.getPosition());
            ps.executeUpdate();
            e.setId(DaoUtil.generatedId(ps));
            return e;
        } catch (SQLException ex) {
            throw new DataAccessException("Mitarbeiter konnte nicht gespeichert werden (E-Mail schon vorhanden?): "
                    + e.getEmail(), ex);
        }
    }

    public Optional<Employee> findById(int id) {
        String sql = "SELECT * FROM employees WHERE employee_id = ?";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Mitarbeiter " + id + " konnte nicht gelesen werden", ex);
        }
    }

    /** Sucht einen Mitarbeiter per E-Mail (Groß-/Kleinschreibung egal). */
    public Optional<Employee> findByEmail(String email) {
        String sql = "SELECT * FROM employees WHERE email = ? COLLATE NOCASE";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new DataAccessException("Mitarbeiter konnte nicht gelesen werden", ex);
        }
    }

    public List<Employee> findAll() {
        String sql = "SELECT * FROM employees ORDER BY last_name, first_name";
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Employee> result = new ArrayList<>();
            while (rs.next()) {
                result.add(map(rs));
            }
            return result;
        } catch (SQLException ex) {
            throw new DataAccessException("Mitarbeiter konnten nicht gelesen werden", ex);
        }
    }

    /** Ändert einen Mitarbeiter. Gibt {@code false} zurück, wenn es die ID nicht gibt. */
    public boolean update(int id, Employee e) {
        String sql = "UPDATE employees SET first_name = ?, last_name = ?, email = ?, position = ? WHERE employee_id = ?";
        try (Connection conn = db.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, e.getFirstName());
            ps.setString(2, e.getLastName());
            ps.setString(3, e.getEmail());
            ps.setString(4, e.getPosition());
            ps.setInt(5, id);
            boolean found = ps.executeUpdate() == 1;
            if (found) {
                e.setId(id);
            }
            return found;
        } catch (SQLException ex) {
            throw new DataAccessException("Mitarbeiter konnte nicht geändert werden (E-Mail schon vorhanden?): "
                    + e.getEmail(), ex);
        }
    }

    /**
     * Löscht einen Mitarbeiter. Gibt {@code false} zurück, wenn es die ID nicht gibt.
     * Hat der Mitarbeiter noch Zeitbuchungen, wird das Löschen abgelehnt.
     */
    public boolean delete(int id) {
        try (Connection conn = db.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM employees WHERE employee_id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new DataAccessException("Mitarbeiter " + id
                    + " kann nicht gelöscht werden, weil noch Zeitbuchungen, Abwesenheiten oder ein Benutzerkonto vorhanden sind", ex);
        }
    }

    public boolean exists(int id) {
        return findById(id).isPresent();
    }

    private static Employee map(ResultSet rs) throws SQLException {
        return new Employee(rs.getInt("employee_id"), rs.getString("first_name"), rs.getString("last_name"),
                rs.getString("email"), rs.getString("position"));
    }
}
