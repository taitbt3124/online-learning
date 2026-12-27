package vn.utc.learning;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Writes enrollment.created / enrollment.cancelled; every change carries a new version. */
@Component
class EnrollmentEvents {
    record Change(UUID enrollmentId, UUID studentId, UUID courseId, long version) {}
    private final OutboxWriter outbox;
    EnrollmentEvents(OutboxWriter outbox) { this.outbox = outbox; }

    void created(Change c) { outbox.append(EventTypes.ENROLLMENT_CREATED, payload(c, "ACTIVE")); }
    void cancelled(Change c) { outbox.append(EventTypes.ENROLLMENT_CANCELLED, payload(c, "CANCELLED")); }
    /** The same event as a cancellation, so every service withdraws access; the reason changes only the notification. */
    void compensated(Change c) {
        var payload = new HashMap<>(payload(c, "CANCELLED"));
        payload.put("reason", "FAILED");
        outbox.append(EventTypes.ENROLLMENT_CANCELLED, payload);
    }

    private static Map<String, Object> payload(Change c, String status) {
        return Map.of("enrollmentId", c.enrollmentId(), "studentId", c.studentId(), "courseId", c.courseId(),
            "version", c.version(), "status", status);
    }
}

/** course.completed from Progress marks the enrollment COMPLETED; cancelled enrollments are left alone. */
@Component
class CourseCompletedHandler implements EventHandler {
    private final JdbcTemplate db;
    CourseCompletedHandler(JdbcTemplate db) { this.db = db; }
    @Override public Set<String> types() { return Set.of(EventTypes.COURSE_COMPLETED); }
    @Override public void handle(EventEnvelope event) {
        db.update("UPDATE enrollments SET completed=true WHERE user_id=? AND course_id=? AND active",
            event.uuid("studentId"), event.uuid("courseId"));
    }
}

/** Compensation: another service could not open access for the new enrollment, so it is cancelled everywhere. */
@Component
class EnrollmentFailedHandler implements EventHandler {
    private final EnrollmentStore store;
    EnrollmentFailedHandler(EnrollmentStore store) { this.store = store; }
    @Override public Set<String> types() { return Set.of(EventTypes.ENROLLMENT_FAILED); }
    @Override public void handle(EventEnvelope event) {
        store.compensate(event.uuid("studentId"), event.uuid("courseId"), event.number("version"));
    }
}

/** Remembers the instructor of each published course for roster permissions. */
@Component
class PublishedCourseHandler implements EventHandler {
    private final JdbcTemplate db;
    PublishedCourseHandler(JdbcTemplate db) { this.db = db; }
    @Override public Set<String> types() { return Set.of(EventTypes.COURSE_PUBLISHED); }
    @Override public void handle(EventEnvelope event) {
        db.update("INSERT INTO published_courses(course_id, instructor_id) VALUES (?,?) ON CONFLICT DO NOTHING",
            event.uuid("courseId"), event.uuid("instructorId"));
    }
}

/** Announces enrollments created before versioned events existed, so other services can build projections. */
@Component
class EnrollmentBackfill implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(EnrollmentBackfill.class);
    private final JdbcTemplate db;
    private final EnrollmentEvents events;
    EnrollmentBackfill(JdbcTemplate db, EnrollmentEvents events) { this.db = db; this.events = events; }

    @Override @Transactional
    public void run(ApplicationArguments args) {
        var rows = db.query("UPDATE enrollments SET version=1 WHERE version=0 RETURNING id, user_id, course_id, active",
            (r, n) -> Map.entry(new EnrollmentEvents.Change(r.getObject("id", UUID.class), r.getObject("user_id", UUID.class),
                r.getObject("course_id", UUID.class), 1), r.getBoolean("active")));
        rows.forEach(e -> { if (e.getValue()) events.created(e.getKey()); else events.cancelled(e.getKey()); });
        if (!rows.isEmpty()) LOG.info("Announced {} existing enrollments", rows.size());
    }
}
