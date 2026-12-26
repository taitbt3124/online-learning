package vn.utc.learning;

/** Role names carried in the JWT claim "role", and the expressions used with @PreAuthorize. */
public final class Roles {
    public static final String STUDENT = "STUDENT";
    public static final String INSTRUCTOR = "INSTRUCTOR";
    public static final String ADMIN = "ADMIN";

    public static final String IS_STUDENT = "hasRole('STUDENT')";
    public static final String IS_INSTRUCTOR = "hasRole('INSTRUCTOR')";
    public static final String IS_ADMIN = "hasRole('ADMIN')";
    public static final String IS_STAFF = "hasAnyRole('INSTRUCTOR','ADMIN')";

    private Roles() {}
}
