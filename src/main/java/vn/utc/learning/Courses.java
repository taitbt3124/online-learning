package vn.utc.learning;

import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/course")
@ConditionalOnProperty(name="app.role", havingValue="course")
class Courses {
    private final JdbcTemplate db;
    Courses(JdbcTemplate db) { this.db=db; }
    record Course(UUID id,String title,UUID instructor) {}
    record Lesson(UUID id,UUID courseId,String title,String content) {}
    record Create(String title,UUID instructor) {}
    record LessonInput(String title,String content) {}
    @GetMapping List<Course> all() {
        return db.query("SELECT * FROM courses ORDER BY title",(r,n)->new Course(r.getObject("id",UUID.class),r.getString("title"),r.getObject("instructor",UUID.class)));
    }
    @GetMapping("/{id}") Course get(@PathVariable UUID id) {
        return all().stream().filter(c->c.id().equals(id)).findFirst().orElseGet(()->ApiSupport.found(null));
    }
    @PostMapping Course create(@RequestBody Create in) {
        ApiSupport.require(in.title()!=null && !in.title().isBlank() && in.instructor()!=null,"Thiếu thông tin khóa học");
        var c=new Course(ApiSupport.id(),in.title(),in.instructor());
        db.update("INSERT INTO courses VALUES (?,?,?)",c.id(),c.title(),c.instructor());
        return c;
    }
    @GetMapping("/{id}/lessons") List<Lesson> lessons(@PathVariable UUID id) {
        get(id);
        return db.query("SELECT * FROM lessons WHERE course_id=? ORDER BY title",(r,n)->new Lesson(r.getObject("id",UUID.class),r.getObject("course_id",UUID.class),r.getString("title"),r.getString("content")),id);
    }
    @PostMapping("/{id}/lessons") Lesson add(@PathVariable UUID id,@RequestBody LessonInput in) {
        get(id);
        ApiSupport.require(in.title()!=null && !in.title().isBlank() && in.content()!=null,"Thiếu nội dung");
        var l=new Lesson(ApiSupport.id(),id,in.title(),in.content());
        db.update("INSERT INTO lessons VALUES (?,?,?,?)",l.id(),id,l.title(),l.content());
        return l;
    }
}
