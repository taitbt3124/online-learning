package vn.utc.learning;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first ADMIN from ADMIN_EMAIL and ADMIN_PASSWORD, and the two demo accounts only when
 * DEMO_USERS_PASSWORD is set. Existing passwords are never overwritten.
 */
@Component
class AccountSeeder implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(AccountSeeder.class);
    private static final UUID STUDENT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID INSTRUCTOR = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private final JdbcTemplate db;
    private final String adminEmail;
    private final String adminPassword;
    private final String demoPassword;

    AccountSeeder(JdbcTemplate db, @Value("${app.seed.admin-email:}") String adminEmail,
        @Value("${app.seed.admin-password:}") String adminPassword, @Value("${app.seed.demo-password:}") String demoPassword) {
        this.db = db; this.adminEmail = adminEmail; this.adminPassword = adminPassword; this.demoPassword = demoPassword;
    }

    @Override @Transactional public void run(ApplicationArguments args) {
        boolean hasAdmin = Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM users WHERE role='ADMIN' AND password_hash IS NOT NULL)", Boolean.class));
        if (!hasAdmin && !adminEmail.isBlank() && !adminPassword.isBlank()) {
            save(UUID.randomUUID(), "Quản trị viên", Roles.ADMIN, AuthService.email(adminEmail), adminPassword);
            LOG.info("Created the first admin account");
        }
        if (!demoPassword.isBlank()) {
            save(STUDENT, "Học viên mẫu", Roles.STUDENT, "student@demo.local", demoPassword);
            save(INSTRUCTOR, "Giảng viên mẫu", Roles.INSTRUCTOR, "instructor@demo.local", demoPassword);
        }
    }

    private void save(UUID id, String name, String role, String email, String password) {
        db.update("""
            INSERT INTO users(id,name,role,email,password_hash) VALUES (?,?,?,?,?)
            ON CONFLICT (id) DO UPDATE SET email=excluded.email, password_hash=excluded.password_hash
            WHERE users.password_hash IS NULL""", id, name, role, email, AuthService.hash(password));
    }
}
