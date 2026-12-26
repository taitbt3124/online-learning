package vn.utc.learning;

import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

@RestController
@RequestMapping("/api/progress")
@ConditionalOnProperty(name="app.role", havingValue="progress")
class Progress {
    private final JdbcTemplate db;
    private final RestClient client;
    private final String enrollmentUrl,courseUrl;
    private final EventPublisher events;
    Progress(JdbcTemplate db,RestClient.Builder builder,@Value("${app.enrollment-url}") String e,@Value("${app.course-url}") String c,EventPublisher events) {
        this.db=db; client=builder.build(); enrollmentUrl=e; courseUrl=c; this.events=events;
    }
    record Input(UUID userId,UUID courseId,UUID lessonId) {}
    record EnrollmentState(UUID userId,UUID courseId,boolean active) {}
    record Lesson(UUID id,UUID courseId,String title,String content) {}
    @PostMapping @Transactional Input complete(@RequestBody Input in) {
        ApiSupport.require(in.userId()!=null && in.courseId()!=null && in.lessonId()!=null,"Thiếu dữ liệu");
        var e=client.get().uri(enrollmentUrl+"/api/enrollment/"+in.userId()+"/"+in.courseId()).retrieve().body(EnrollmentState.class);
        ApiSupport.require(e!=null && e.active(),"Chưa ghi danh");
        var lessons=client.get().uri(courseUrl+"/api/course/"+in.courseId()+"/lessons").retrieve().body(Lesson[].class);
        ApiSupport.require(lessons!=null && Arrays.stream(lessons).anyMatch(l->l.id().equals(in.lessonId())),"Bài học không thuộc khóa học");
        // Serialize completion checks for the same learner and course.
        db.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",in.userId()+":"+in.courseId());
        db.update("INSERT INTO progress(user_id,lesson_id,course_id) VALUES (?,?,?) ON CONFLICT DO NOTHING",in.userId(),in.lessonId(),in.courseId());
        Integer count=db.queryForObject("SELECT count(*) FROM progress WHERE user_id=? AND course_id=?",Integer.class,in.userId(),in.courseId());
        if(count!=null && count==lessons.length && lessons.length>0) {
            int inserted=db.update("INSERT INTO course_completions(user_id,course_id) VALUES (?,?) ON CONFLICT DO NOTHING",in.userId(),in.courseId());
            if(inserted>0) events.publish("completed",in.userId(),"Đã hoàn thành khóa học "+in.courseId(),in.courseId());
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
        var lessons=client.get().uri(courseUrl+"/api/course/"+course+"/lessons").retrieve().body(Lesson[].class);
        int total=lessons==null?0:lessons.length;
        int completed=db.queryForObject("SELECT count(*) FROM progress WHERE user_id=? AND course_id=?",Integer.class,user,course);
        return new Summary(course,completed,total,total==0?0:100.0*completed/total);
    }
    @GetMapping("/{user}") List<Input> list(@PathVariable UUID user) {
        return db.query("SELECT * FROM progress WHERE user_id=?",(r,n)->new Input(r.getObject("user_id",UUID.class),r.getObject("course_id",UUID.class),r.getObject("lesson_id",UUID.class)),user);
    }
}
