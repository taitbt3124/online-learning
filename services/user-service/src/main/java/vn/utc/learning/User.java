package vn.utc.learning;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/** Account as returned by the API; never carries the password hash. */
record User(UUID id, String email, String fullName, String role, boolean enabled) {
    static User map(ResultSet r, int row) throws SQLException {
        return new User(r.getObject("id", UUID.class), r.getString("email"), r.getString("name"), r.getString("role"),
            r.getBoolean("enabled"));
    }
}
