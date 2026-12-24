package timesheet.dao;

import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import timesheet.model.Employee;

/** Datenbankzugriff für Mitarbeiter. */
@Repository
public class EmployeeDao {

    private static final RowMapper<Employee> MAPPER = (rs, row) -> new Employee(rs.getInt("employee_id"),
            rs.getString("first_name"), rs.getString("last_name"), rs.getString("email"), rs.getString("position"));

    private final JdbcTemplate jdbc;

    public EmployeeDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Speichert einen neuen Mitarbeiter und setzt dessen ID. */
    public Employee create(Employee e) {
        try {
            e.setId(Inserts.insert(jdbc,
                    "INSERT INTO employees (first_name, last_name, email, position) VALUES (?, ?, ?, ?)",
                    e.getFirstName(), e.getLastName(), e.getEmail(), e.getPosition()));
            return e;
        } catch (DataAccessException ex) {
            throw new ConflictException("Es gibt bereits einen Mitarbeiter mit der E-Mail " + e.getEmail(), ex);
        }
    }

    public Optional<Employee> findById(int id) {
        return jdbc.query("SELECT * FROM employees WHERE employee_id = ?", MAPPER, id).stream().findFirst();
    }

    /** Sucht einen Mitarbeiter per E-Mail (Groß-/Kleinschreibung egal). */
    public Optional<Employee> findByEmail(String email) {
        return jdbc.query("SELECT * FROM employees WHERE email = ? COLLATE NOCASE", MAPPER, email).stream().findFirst();
    }

    public List<Employee> findAll() {
        return jdbc.query("SELECT * FROM employees ORDER BY last_name, first_name", MAPPER);
    }

    /** Ändert einen Mitarbeiter. Gibt {@code false} zurück, wenn es die ID nicht gibt. */
    public boolean update(int id, Employee e) {
        try {
            boolean found = jdbc.update(
                    "UPDATE employees SET first_name = ?, last_name = ?, email = ?, position = ? WHERE employee_id = ?",
                    e.getFirstName(), e.getLastName(), e.getEmail(), e.getPosition(), id) == 1;
            if (found) {
                e.setId(id);
            }
            return found;
        } catch (DataAccessException ex) {
            throw new ConflictException("Es gibt bereits einen Mitarbeiter mit der E-Mail " + e.getEmail(), ex);
        }
    }

    /** Löscht einen Mitarbeiter. Hat er noch Buchungen oder ein Konto, lehnt die Datenbank das ab. */
    public boolean delete(int id) {
        try {
            return jdbc.update("DELETE FROM employees WHERE employee_id = ?", id) == 1;
        } catch (DataAccessException ex) {
            throw new ConflictException("Mitarbeiter " + id
                    + " kann nicht gelöscht werden, weil noch Zeitbuchungen oder ein Benutzerkonto vorhanden sind", ex);
        }
    }

    public boolean exists(int id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM employees WHERE employee_id = ?", Integer.class, id) > 0;
    }
}
