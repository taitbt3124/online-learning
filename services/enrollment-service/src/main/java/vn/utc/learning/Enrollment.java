package vn.utc.learning;

import java.util.*;
import org.springframework.transaction.annotation.Transactional;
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
    private final String courseUrl,userUrl;
    private final EnrollmentEvents events;
    Enrollment(JdbcTemplate db, RestClient.Builder builder, @Value("${app.course-url}") String url,
        @Value("${app.user-url}") String userUrl, EnrollmentEvents events) {
        this.db=db; this.client=builder.build(); this.courseUrl=url; this.userUrl=userUrl; this.events=events;
    }
    record CourseState(UUID id,String title,UUID instructor,String status) {}
    record Input(UUID userId,UUID courseId) {}
    record Entry(UUID userId,UUID courseId,boolean active) {}
    record UserReference(UUID id) {}
    @GetMapping("/{user}/{course}") Entry get(@PathVariable UUID user,@PathVariable UUID course) {
        boolean active=Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM enrollments WHERE user_id=? AND course_id=? AND active)",Boolean.class,user,course));
        return new Entry(user,course,active);
    }
    @PostMapping @Transactional Entry enroll(@RequestBody Input in) {
        ApiSupport.require(in.userId()!=null && in.courseId()!=null,"Thiếu học viên hoặc khóa học");
        try {
            client.get().uri(userUrl+"/api/user/"+in.userId()).retrieve().body(UserReference.class);
        } catch(org.springframework.web.client.HttpClientErrorException.NotFound ex) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Không tìm thấy học viên");
        }
        var course=client.get().uri(courseUrl+"/api/course/"+in.courseId()).retrieve().body(CourseState.class);
        ApiSupport.require(course!=null && "PUBLISHED".equals(course.status()),"Khóa học chưa xuất bản");
        var changed=db.query("""
            INSERT INTO enrollments(user_id,course_id,active,version) VALUES (?,?,true,1)
            ON CONFLICT(user_id,course_id) DO UPDATE SET active=true, completed=false, version=enrollments.version+1
            WHERE NOT enrollments.active RETURNING id, version""",
            (r,n)->new EnrollmentEvents.Change(r.getObject("id",UUID.class),in.userId(),in.courseId(),r.getLong("version")),
            in.userId(),in.courseId());
        changed.forEach(c->events.created(c));
        return new Entry(in.userId(),in.courseId(),true);
    }
    record EnrollmentView(UUID userId,UUID courseId,String status) {}
    @GetMapping("/course/{course}") List<EnrollmentView> roster(@PathVariable UUID course) {
        return db.query("SELECT * FROM enrollments WHERE course_id=? AND active ORDER BY user_id",(r,n)->
            new EnrollmentView(r.getObject("user_id",UUID.class),course,r.getBoolean("completed")?"COMPLETED":"ACTIVE"),course);
    }
    @GetMapping("/student/{user}") java.util.List<EnrollmentView> list(@PathVariable UUID user) {
        return db.query("SELECT * FROM enrollments WHERE user_id=?",(r,n)->new EnrollmentView(user,r.getObject("course_id",UUID.class),
            !r.getBoolean("active")?"CANCELLED":r.getBoolean("completed")?"COMPLETED":"ACTIVE"),user);
    }
    @DeleteMapping("/{user}/{course}") @Transactional Entry cancel(@PathVariable UUID user,@PathVariable UUID course) {
        Boolean completed=db.queryForObject("SELECT EXISTS(SELECT 1 FROM enrollments WHERE user_id=? AND course_id=? AND completed)",Boolean.class,user,course);
        if(Boolean.TRUE.equals(completed)) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Khóa học đã hoàn thành");
        var changed=db.query("UPDATE enrollments SET active=false, version=version+1 WHERE user_id=? AND course_id=? AND active RETURNING id, version",
            (r,n)->new EnrollmentEvents.Change(r.getObject("id",UUID.class),user,course,r.getLong("version")),user,course);
        changed.forEach(c->events.cancelled(c));
        return new Entry(user,course,false);
    }
}
