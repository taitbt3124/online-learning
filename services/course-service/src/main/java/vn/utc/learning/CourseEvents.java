package vn.utc.learning;

import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the list of active learners per course, used to decide who may read lesson content. */
@Component
class CourseEnrollmentHandler implements EventHandler {
    private final JdbcTemplate db;
    CourseEnrollmentHandler(JdbcTemplate db) { this.db = db; }
    @Override public Set<String> types() { return Set.of(EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED); }
    @Override public void handle(EventEnvelope event) { EnrollmentProjection.apply(db, event); }
    @Override public EventEnvelope compensation(EventEnvelope failed) { return EnrollmentProjection.compensation(failed); }
}

/** Emits course.published once for courses that were published before the event existed (demo data, old rows). */
@Component
@Order(10)
class PublishedCourseBackfill implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(PublishedCourseBackfill.class);
    private final JdbcTemplate db;
    private final CourseService courses;
    PublishedCourseBackfill(JdbcTemplate db, CourseService courses) { this.db = db; this.courses = courses; }

    @Override @Transactional
    public void run(ApplicationArguments args) {
        var ids = db.queryForList("SELECT id FROM courses WHERE status='PUBLISHED' AND NOT announced FOR UPDATE", UUID.class);
        for (UUID id : ids) {
            courses.announce(courses.get(id));
            db.update("UPDATE courses SET announced=true WHERE id=?", id);
        }
        if (!ids.isEmpty()) LOG.info("Announced {} previously published courses", ids.size());
    }
}
