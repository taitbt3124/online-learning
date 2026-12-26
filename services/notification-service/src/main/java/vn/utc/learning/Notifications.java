package vn.utc.learning;

import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notification")
@ConditionalOnProperty(name="app.role", havingValue="notification")
class Notifications {
    private final JdbcTemplate db;
    Notifications(JdbcTemplate db) { this.db=db; }
    record Notice(UUID eventId,String type,String message,boolean read) {}
    @PatchMapping("/{id}/read") void read(@PathVariable UUID id,@RequestParam UUID user) {
        int changed=db.update("UPDATE notifications SET read_at=COALESCE(read_at,now()) WHERE event_id=? AND user_id=?",id,user);
        if(changed==0) throw Errors.notFound("Không tìm thấy thông báo");
    }
    @GetMapping("/{user}") List<Notice> list(@PathVariable UUID user) {
        return db.query("SELECT * FROM notifications WHERE user_id=? ORDER BY created_at DESC",(r,n)->new Notice(
            r.getObject("event_id",UUID.class),r.getString("type"),r.getString("message"),r.getTimestamp("read_at")!=null),user);
    }
}

/** Turns learning events into in-app notifications. One event creates at most one notification (event_id PK). */
@Component
class NotificationHandler implements EventHandler {
    private final JdbcTemplate db;
    NotificationHandler(JdbcTemplate db) { this.db=db; }
    @Override public Set<String> types() {
        return Set.of(EventTypes.COURSE_PUBLISHED,EventTypes.ENROLLMENT_CREATED,EventTypes.ENROLLMENT_CANCELLED,
            EventTypes.COURSE_COMPLETED,EventTypes.ASSESSMENT_SUBMITTED,EventTypes.ASSESSMENT_GRADED);
    }
    private String title(UUID course) {
        var rows=db.queryForList("SELECT title FROM courses WHERE course_id=?",String.class,course);
        return rows.isEmpty()?"(mã "+course+")":"\""+rows.getFirst()+"\"";
    }
    private void notify(EventEnvelope e,UUID user,String message) {
        db.update("INSERT INTO notifications(event_id,user_id,type,message) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",
            e.eventId(),user,e.type(),message);
    }
    @Override public void handle(EventEnvelope e) {
        switch(e.type()) {
            case EventTypes.COURSE_PUBLISHED -> db.update(
                "INSERT INTO courses(course_id,title,instructor_id) VALUES (?,?,?) ON CONFLICT (course_id) DO UPDATE SET title=excluded.title",
                e.uuid("courseId"),e.text("title"),e.uuid("instructorId"));
            case EventTypes.ENROLLMENT_CREATED -> notify(e,e.uuid("studentId"),"Bạn đã ghi danh khóa học "+title(e.uuid("courseId")));
            case EventTypes.ENROLLMENT_CANCELLED -> notify(e,e.uuid("studentId"),"Bạn đã hủy ghi danh khóa học "+title(e.uuid("courseId")));
            case EventTypes.COURSE_COMPLETED -> notify(e,e.uuid("studentId"),"Chúc mừng! Bạn đã hoàn thành khóa học "+title(e.uuid("courseId")));
            case EventTypes.ASSESSMENT_SUBMITTED -> notify(e,e.uuid("instructorId"),"Có bài nộp mới cần chấm ở khóa học "+title(e.uuid("courseId")));
            case EventTypes.ASSESSMENT_GRADED -> notify(e,e.uuid("studentId"),"Kết quả bài kiểm tra: "+e.number("score")+" điểm");
            default -> { }
        }
    }
}
