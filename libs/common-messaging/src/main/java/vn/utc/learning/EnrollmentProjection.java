package vn.utc.learning;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Local copy of enrollment state built from enrollment.* events (table active_enrollments).
 * Events with a version older than the stored one are ignored, so out-of-order delivery is safe.
 * Cancelled rows are kept to compare versions.
 */
public final class EnrollmentProjection {
    private EnrollmentProjection() {}

    public static boolean apply(JdbcTemplate db, EventEnvelope event) {
        boolean active = EventTypes.ENROLLMENT_CREATED.equals(event.type());
        return db.update("""
            INSERT INTO active_enrollments(student_id, course_id, version, active) VALUES (?,?,?,?)
            ON CONFLICT (student_id, course_id) DO UPDATE SET version = excluded.version, active = excluded.active
            WHERE active_enrollments.version < excluded.version
            """, event.uuid("studentId"), event.uuid("courseId"), event.number("version"), active) == 1;
    }

    public static boolean isActive(JdbcTemplate db, UUID student, UUID course) {
        return Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM active_enrollments WHERE student_id=? AND course_id=? AND active)",
            Boolean.class, student, course));
    }
}
