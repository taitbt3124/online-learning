package vn.utc.learning;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/progress")
class ProgressController {
    private final ProgressService service;
    ProgressController(ProgressService service) { this.service = service; }

    @PutMapping("/lessons/{lessonId}/complete") @PreAuthorize(Roles.IS_STUDENT)
    ProgressService.Summary complete(@PathVariable UUID lessonId) {
        return service.completeLesson(CurrentUser.get().id(), lessonId);
    }

    @GetMapping("/courses/{courseId}") @PreAuthorize(Roles.IS_STUDENT)
    ProgressService.Summary summary(@PathVariable UUID courseId) { return service.summary(CurrentUser.get().id(), courseId); }

    @GetMapping("/courses/{courseId}/report") @PreAuthorize(Roles.IS_STAFF)
    ProgressService.Report report(@PathVariable UUID courseId) { return service.report(courseId, CurrentUser.get()); }
}

/** Lesson completion. Course structure and enrollment state come from local projections fed by events. */
@Service
class ProgressService {
    record Summary(UUID courseId, int completed, int total, double percent, List<UUID> completedLessonIds) {}
    record Learner(UUID studentId, int completed, double percent) {}
    record Report(UUID courseId, int totalLessons, double averagePercent, List<Learner> learners) {}
    private final JdbcTemplate db;
    private final OutboxWriter outbox;
    ProgressService(JdbcTemplate db, OutboxWriter outbox) { this.db = db; this.outbox = outbox; }

    static double percent(int done, int total) { return total == 0 ? 0 : Math.min(100, 100.0 * done / total); }

    private int totalLessons(UUID course) {
        return db.queryForObject("SELECT count(*) FROM course_lessons WHERE course_id=?", Integer.class, course);
    }

    /** Safe to repeat: the primary keys keep one row per lesson and one completion event per course. */
    @Transactional Summary completeLesson(UUID student, UUID lesson) {
        var courses = db.queryForList("SELECT course_id FROM course_lessons WHERE lesson_id=?", UUID.class, lesson);
        if (courses.isEmpty()) throw Errors.notFound("Không tìm thấy bài học");
        UUID course = courses.getFirst();
        // The row lock serialises completions of one learner, so the last two lessons cannot race.
        var enrolled = db.queryForList(
            "SELECT active FROM active_enrollments WHERE student_id=? AND course_id=? FOR UPDATE", Boolean.class, student, course);
        if (enrolled.isEmpty() || !enrolled.getFirst()) throw Errors.forbidden("Bạn chưa ghi danh khóa học này");
        db.update("INSERT INTO progress(user_id,lesson_id,course_id) VALUES (?,?,?) ON CONFLICT DO NOTHING", student, lesson, course);
        Summary summary = summary(student, course);
        if (summary.total() > 0 && summary.completed() >= summary.total()) {
            int inserted = db.update("INSERT INTO course_completions(user_id,course_id) VALUES (?,?) ON CONFLICT DO NOTHING", student, course);
            if (inserted > 0) outbox.append(EventTypes.COURSE_COMPLETED, Map.of("studentId", student, "courseId", course));
        }
        return summary;
    }

    Summary summary(UUID student, UUID course) {
        var done = db.queryForList("SELECT lesson_id FROM progress WHERE user_id=? AND course_id=? ORDER BY completed_at, lesson_id",
            UUID.class, student, course);
        int total = totalLessons(course);
        return new Summary(course, done.size(), total, percent(done.size(), total), done);
    }

    Report report(UUID course, CurrentUser user) {
        var owners = db.queryForList("SELECT instructor_id FROM course_lessons WHERE course_id=? LIMIT 1", UUID.class, course);
        if (owners.isEmpty()) throw Errors.notFound("Không tìm thấy khóa học đã xuất bản");
        user.requireOwnerOrAdmin(owners.getFirst());
        int total = totalLessons(course);
        var learners = db.query("""
            SELECT e.student_id, count(p.lesson_id) AS done FROM active_enrollments e
            LEFT JOIN progress p ON p.user_id=e.student_id AND p.course_id=e.course_id
            WHERE e.course_id=? AND e.active GROUP BY e.student_id ORDER BY e.student_id""",
            (r, n) -> new Learner(r.getObject("student_id", UUID.class), r.getInt("done"), percent(r.getInt("done"), total)), course);
        return new Report(course, total, learners.stream().mapToDouble(Learner::percent).average().orElse(0), learners);
    }
}

/** Builds course_lessons from course.published and active_enrollments from enrollment.*. */
@Component
class ProgressProjection implements EventHandler {
    private final JdbcTemplate db;
    ProgressProjection(JdbcTemplate db) { this.db = db; }

    @Override public Set<String> types() {
        return Set.of(EventTypes.COURSE_PUBLISHED, EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED);
    }

    @Override public EventEnvelope compensation(EventEnvelope failed) { return EnrollmentProjection.compensation(failed); }

    @Override public void handle(EventEnvelope event) {
        if (!event.type().equals(EventTypes.COURSE_PUBLISHED)) {
            EnrollmentProjection.apply(db, event);
            return;
        }
        UUID course = event.uuid("courseId");
        UUID instructor = event.uuid("instructorId");
        for (var lesson : event.payload().withArray("lessonIds")) {
            db.update("INSERT INTO course_lessons(lesson_id,course_id,instructor_id) VALUES (?,?,?) ON CONFLICT DO NOTHING",
                UUID.fromString(lesson.asString()), course, instructor);
        }
    }
}
