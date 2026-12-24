package timesheet.auth;

/**
 * Gemeinsame Rechteprüfungen für die Controller. Admins dürfen alles,
 * Mitarbeiter nur ihre eigenen Daten. Verstöße ergeben HTTP 403.
 */
public final class Access {

    private Access() {
    }

    public static void requireAdmin(User me) {
        if (!me.isAdmin()) {
            throw new ForbiddenException("Dafür sind Admin-Rechte nötig");
        }
    }

    /** Admin oder der Mitarbeiter selbst. */
    public static boolean isSelfOrAdmin(User me, int employeeId) {
        return me.isAdmin() || me.employeeId() == employeeId;
    }

    /** Wie {@link #isSelfOrAdmin}, wirft sonst eine {@link ForbiddenException} mit der Meldung. */
    public static void requireSelfOrAdmin(User me, int employeeId, String message) {
        if (!isSelfOrAdmin(me, employeeId)) {
            throw new ForbiddenException(message);
        }
    }
}
