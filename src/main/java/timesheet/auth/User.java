package timesheet.auth;

/** Ein Benutzerkonto (ohne Passwort-Hash). */
public record User(int id, String email, Role role, int employeeId) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
