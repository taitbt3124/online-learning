package vn.utc.learning;

import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Lesson completion. Course structure and enrollment state come from local projections fed by events. */
@RestController
@RequestMapping("/api/progress")
@ConditionalOnProperty(name="app.role", havingValue="progress")
class Progress {
    private final JdbcTemplate db;
    private final OutboxWriter outbox;
    Progress(JdbcTemplate db,OutboxWriter outbox) { this.db=db; this.outbox=outbox; }
    record Input(UUID userId,UUID courseId,UUID lessonId) {}

    private int totalLessons(UUID course) {
        return db.queryForObject("SELECT count(*) FROM course_lessons WHERE course_id=?",Integer.class,course);
    }

    @PostMapping @Transactional Input complete(@RequestBody Input in) {
        ApiSupport.require(in.userId()!=null && in.courseId()!=null && in.lessonId()!=null,"Thiếu dữ liệu");
        ApiSupport.require(EnrollmentProjection.isActive(db,in.userId(),in.courseId()),"Chưa ghi danh");
        ApiSupport.require(Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM course_lessons WHERE lesson_id=? AND course_id=?)",Boolean.class,in.lessonId(),in.courseId())),
            "Bài học không thuộc khóa học");
        // Serialize completion checks for the same learner and course so the last two lessons cannot race.
        db.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",in.userId()+":"+in.courseId());
        db.update("INSERT INTO progress(user_id,lesson_id,course_id) VALUES (?,?,?) ON CONFLICT DO NOTHING",in.userId(),in.lessonId(),in.courseId());
        int done=db.queryForObject("SELECT count(*) FROM progress WHERE user_id=? AND course_id=?",Integer.class,in.userId(),in.courseId());
        int total=totalLessons(in.courseId());
        if(total>0 && done>=total) {
            int inserted=db.update("INSERT INTO course_completions(user_id,course_id) VALUES (?,?) ON CONFLICT DO NOTHING",in.userId(),in.courseId());
            if(inserted>0) outbox.append(EventTypes.COURSE_COMPLETED,Map.of("studentId",in.userId(),"courseId",in.courseId()));
        }
        return in;
    }
    record Summary(UUID courseId,int completed,int total,double percent) {}
    record LearnerProgress(UUID userId,int completed) {}
    @GetMapping("/courses/{course}/stats") List<LearnerProgress> stats(@PathVariable UUID course) {
        return db.query("SELECT user_id,count(*) AS completed FROM progress WHERE course_id=? GROUP BY user_id ORDER BY user_id",
            (r,n)->new LearnerProgress(r.getObject("user_id",UUID.class),r.getInt("completed")),course);
    }
    @GetMapping("/{user}/courses/{course}") Summary summary(@PathVariable UUID user,@PathVariable UUID course) {
        int total=totalLessons(course);
        int completed=db.queryForObject("SELECT count(*) FROM progress WHERE user_id=? AND course_id=?",Integer.class,user,course);
        return new Summary(course,completed,total,total==0?0:100.0*completed/total);
    }
    @GetMapping("/{user}") List<Input> list(@PathVariable UUID user) {
        return db.query("SELECT * FROM progress WHERE user_id=?",(r,n)->new Input(r.getObject("user_id",UUID.class),r.getObject("course_id",UUID.class),r.getObject("lesson_id",UUID.class)),user);
    }
}

/** Builds course_lessons from course.published and active_enrollments from enrollment.*. */
@Component
class ProgressProjection implements EventHandler {
    private final JdbcTemplate db;
    ProgressProjection(JdbcTemplate db) { this.db=db; }
    @Override public Set<String> types() {
        return Set.of(EventTypes.COURSE_PUBLISHED,EventTypes.ENROLLMENT_CREATED,EventTypes.ENROLLMENT_CANCELLED);
    }
    @Override public void handle(EventEnvelope event) {
        if(!event.type().equals(EventTypes.COURSE_PUBLISHED)) { EnrollmentProjection.apply(db,event); return; }
        UUID course=event.uuid("courseId"), instructor=event.uuid("instructorId");
        for(var lesson:event.payload().withArray("lessonIds")) {
            db.update("INSERT INTO course_lessons(lesson_id,course_id,instructor_id) VALUES (?,?,?) ON CONFLICT DO NOTHING",
                UUID.fromString(lesson.asText()),course,instructor);
        }
    }
}
