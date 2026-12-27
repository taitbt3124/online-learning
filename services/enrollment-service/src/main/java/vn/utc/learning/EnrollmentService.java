package vn.utc.learning;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

/** Enrollment as returned by the API. Status is ACTIVE, COMPLETED or CANCELLED. */
record Enrollment(UUID id, UUID studentId, UUID courseId, String status) {
    static Enrollment map(ResultSet r, int row) throws SQLException {
        String status = !r.getBoolean("active") ? "CANCELLED" : r.getBoolean("completed") ? "COMPLETED" : "ACTIVE";
        return new Enrollment(r.getObject("id", UUID.class), r.getObject("user_id", UUID.class), r.getObject("course_id", UUID.class), status);
    }
    boolean cancelled() { return "CANCELLED".equals(status); }
}

/** Calls Course Service with timeout, bounded retry, the caller's token and the Correlation ID (see WebInfrastructure). */
@Component
class CourseClient {
    record CourseSummary(UUID id, String title, UUID instructorId, String status) {}
    private final RestClient client;
    private final String url;
    CourseClient(RestClient.Builder builder, @Value("${app.course-url}") String url) { this.client = builder.build(); this.url = url; }
    CourseSummary getCourse(UUID id) {
        return client.get().uri(url + "/api/v1/courses/{id}/summary", id).retrieve().body(CourseSummary.class);
    }
}

@Service
class EnrollmentService {
    record Result(Enrollment enrollment, boolean created) {}
    record Stats(long active, long completed, long cancelled) {}
    private final EnrollmentStore store;
    private final CourseClient courses;
    private final JdbcTemplate db;
    EnrollmentService(EnrollmentStore store, CourseClient courses, JdbcTemplate db) {
        this.store = store; this.courses = courses; this.db = db;
    }

    /** Not transactional: no database connection is held while waiting for Course Service. */
    Result enroll(UUID student, UUID course) {
        ApiSupport.require(course != null, "Thiếu mã khóa học");
        var existing = store.find(student, course);
        if (existing != null && !existing.cancelled()) return new Result(existing, false);
        var summary = courses.getCourse(course);
        if (summary == null) throw Errors.unavailable("Dịch vụ khóa học chưa sẵn sàng");
        if (!"PUBLISHED".equals(summary.status())) throw Errors.conflict("Khóa học chưa xuất bản");
        return store.activate(student, course);
    }

    void cancel(UUID id, UUID student) { store.cancel(id, student); }

    List<Enrollment> listByStudent(UUID student) {
        return db.query("SELECT * FROM enrollments WHERE user_id=? ORDER BY course_id", Enrollment::map, student);
    }

    Page<Enrollment> listByCourse(UUID course, CurrentUser user, Page.Request page) {
        requireCourseAccess(course, user);
        long total = db.queryForObject("SELECT count(*) FROM enrollments WHERE course_id=? AND active", Long.class, course);
        return page.of(db.query("SELECT * FROM enrollments WHERE course_id=? AND active ORDER BY user_id LIMIT ? OFFSET ?",
            Enrollment::map, course, page.size(), page.offset()), total);
    }

    Stats stats(UUID course, CurrentUser user) {
        requireCourseAccess(course, user);
        return db.queryForObject("""
            SELECT count(*) FILTER (WHERE active AND NOT completed) AS active, count(*) FILTER (WHERE active AND completed) AS completed,
              count(*) FILTER (WHERE NOT active) AS cancelled FROM enrollments WHERE course_id=?""",
            (r, n) -> new Stats(r.getLong("active"), r.getLong("completed"), r.getLong("cancelled")), course);
    }

    private void requireCourseAccess(UUID course, CurrentUser user) {
        var owners = db.queryForList("SELECT instructor_id FROM published_courses WHERE course_id=?", UUID.class, course);
        if (owners.isEmpty()) throw Errors.notFound("Không tìm thấy khóa học đã xuất bản");
        user.requireOwnerOrAdmin(owners.getFirst());
    }
}

/** Enrollment writes; each one commits together with its outbox event. */
@Component
class EnrollmentStore {
    private final JdbcTemplate db;
    private final EnrollmentEvents events;
    EnrollmentStore(JdbcTemplate db, EnrollmentEvents events) { this.db = db; this.events = events; }

    Enrollment find(UUID student, UUID course) {
        var rows = db.query("SELECT * FROM enrollments WHERE user_id=? AND course_id=?", Enrollment::map, student, course);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** The primary key (student, course) makes concurrent duplicates return the same row and only one event. */
    @Transactional EnrollmentService.Result activate(UUID student, UUID course) {
        var changed = db.query("""
            INSERT INTO enrollments(user_id,course_id,active,version) VALUES (?,?,true,1)
            ON CONFLICT(user_id,course_id) DO UPDATE SET active=true, completed=false, version=enrollments.version+1
            WHERE NOT enrollments.active RETURNING id, version""",
            (r, n) -> new EnrollmentEvents.Change(r.getObject("id", UUID.class), student, course, r.getLong("version")), student, course);
        changed.forEach(events::created);
        return new EnrollmentService.Result(find(student, course), !changed.isEmpty());
    }

    @Transactional void cancel(UUID id, UUID student) {
        var rows = db.query("SELECT * FROM enrollments WHERE id=? FOR UPDATE", Enrollment::map, id);
        if (rows.isEmpty()) throw Errors.notFound("Không tìm thấy ghi danh");
        var enrollment = rows.getFirst();
        if (!enrollment.studentId().equals(student)) throw Errors.forbidden("Đây không phải ghi danh của bạn");
        if ("COMPLETED".equals(enrollment.status())) throw Errors.conflict("Khóa học đã hoàn thành");
        if (enrollment.cancelled()) return;
        long version = db.queryForObject("UPDATE enrollments SET active=false, version=version+1 WHERE id=? RETURNING version", Long.class, id);
        events.cancelled(new EnrollmentEvents.Change(id, student, enrollment.courseId(), version));
    }

    /** Undoes the enrollment with exactly this version; one that was cancelled, renewed or completed since is left alone. */
    @Transactional void compensate(UUID student, UUID course, long failedVersion) {
        db.query("""
            UPDATE enrollments SET active=false, version=version+1
            WHERE user_id=? AND course_id=? AND version=? AND active AND NOT completed RETURNING id, version""",
            (r, n) -> new EnrollmentEvents.Change(r.getObject("id", UUID.class), student, course, r.getLong("version")),
            student, course, failedVersion).forEach(events::compensated);
    }
}
