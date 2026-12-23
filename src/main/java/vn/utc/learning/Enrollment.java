package vn.utc.learning;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

@RestController
@RequestMapping("/api/enrollment")
@ConditionalOnProperty(name="app.role", havingValue="enrollment")
class Enrollment {
    private final JdbcTemplate db;
    private final RestClient client;
    private final String courseUrl;
    private final EventPublisher events;
    Enrollment(JdbcTemplate db, RestClient.Builder builder, @Value("${app.course-url}") String url, EventPublisher events) {
        this.db=db; this.client=builder.build(); this.courseUrl=url; this.events=events;
    }
    record Input(UUID userId,UUID courseId) {}
    record Entry(UUID userId,UUID courseId,boolean active) {}
    @GetMapping("/{user}/{course}") Entry get(@PathVariable UUID user,@PathVariable UUID course) {
        boolean active=Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM enrollments WHERE user_id=? AND course_id=? AND active)",Boolean.class,user,course));
        return new Entry(user,course,active);
    }
    @PostMapping Entry enroll(@RequestBody Input in) {
        ApiSupport.require(in.userId()!=null && in.courseId()!=null,"Thiếu học viên hoặc khóa học");
        client.get().uri(courseUrl+"/api/course/"+in.courseId()).retrieve().toBodilessEntity();
        int changed=db.update("INSERT INTO enrollments(user_id,course_id,active) VALUES (?,?,true) ON CONFLICT(user_id,course_id) DO UPDATE SET active=true WHERE NOT enrollments.active",in.userId(),in.courseId());
        if(changed>0) events.publish("enrolled",in.userId(),"Đã ghi danh khóa học "+in.courseId());
        return new Entry(in.userId(),in.courseId(),true);
    }
    @DeleteMapping("/{user}/{course}") Entry cancel(@PathVariable UUID user,@PathVariable UUID course) {
        db.update("UPDATE enrollments SET active=false WHERE user_id=? AND course_id=?",user,course);
        return new Entry(user,course,false);
    }
}
