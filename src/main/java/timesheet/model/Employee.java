package timesheet.model;

import java.util.Objects;

/** Ein Mitarbeiter. {@code id} ist {@code null}, solange er noch nicht gespeichert wurde. */
public class Employee {

    private Integer id;
    private final String firstName;
    private final String lastName;
    private final String email;
    private final String position;

    public Employee(String firstName, String lastName, String email, String position) {
        this(null, firstName, lastName, email, position);
    }

    public Employee(Integer id, String firstName, String lastName, String email, String position) {
        this.id = id;
        this.firstName = requireText(firstName, "Vorname");
        this.lastName = requireText(lastName, "Nachname");
        this.email = requireText(email, "E-Mail");
        if (!email.contains("@")) {
            throw new IllegalArgumentException("Ungültige E-Mail-Adresse: " + email);
        }
        this.position = position;
    }

    static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " darf nicht leer sein");
        }
        return value.trim();
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getEmail() { return email; }
    public String getPosition() { return position; }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Employee)) return false;
        Employee e = (Employee) o;
        return Objects.equals(id, e.id) && firstName.equals(e.firstName) && lastName.equals(e.lastName)
                && email.equals(e.email) && Objects.equals(position, e.position);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, firstName, lastName, email, position);
    }

    @Override
    public String toString() {
        return id + "\t" + getFullName() + "\t" + email + "\t" + (position == null ? "" : position);
    }
}
