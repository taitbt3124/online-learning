package vn.utc.learning;

import java.util.*;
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
    Progress(JdbcTemplate db,RestClient.Builder builder,@Value("${app.enrollment-url}") String e,@Value("${app.course-url}") String c) {
        this.db=db; client=builder.build(); enrollmentUrl=e; courseUrl=c;
    }
    record Input(UUID userId,UUID courseId,UUID lessonId) {}
    record EnrollmentState(UUID userId,UUID courseId,boolean active) {}
    record Lesson(UUID id,UUID courseId,String title,String content) {}
    @PostMapping Input complete(@RequestBody Input in) {
        ApiSupport.require(in.userId()!=null && in.courseId()!=null && in.lessonId()!=null,"Thiếu dữ liệu");
        var e=client.get().uri(enrollmentUrl+"/api/enrollment/"+in.userId()+"/"+in.courseId()).retrieve().body(EnrollmentState.class);
        ApiSupport.require(e!=null && e.active(),"Chưa ghi danh");
        var lessons=client.get().uri(courseUrl+"/api/course/"+in.courseId()+"/lessons").retrieve().body(Lesson[].class);
        ApiSupport.require(lessons!=null && Arrays.stream(lessons).anyMatch(l->l.id().equals(in.lessonId())),"Bài học không thuộc khóa học");
        db.update("INSERT INTO progress(user_id,lesson_id,course_id) VALUES (?,?,?) ON CONFLICT DO NOTHING",in.userId(),in.lessonId(),in.courseId());
        return in;
    }
    @GetMapping("/{user}") List<Input> list(@PathVariable UUID user) {
        return db.query("SELECT * FROM progress WHERE user_id=?",(r,n)->new Input(r.getObject("user_id",UUID.class),r.getObject("course_id",UUID.class),r.getObject("lesson_id",UUID.class)),user);
    }
}
