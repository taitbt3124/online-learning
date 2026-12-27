package vn.utc.learning;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {
    private final NotificationService service;
    NotificationController(NotificationService service) { this.service = service; }

    @GetMapping("/me")
    Page<NotificationService.Notice> mine(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(CurrentUser.get().id(), new Page.Request(page, size));
    }

    @PatchMapping("/{id}/read") @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@PathVariable UUID id) { service.markRead(id, CurrentUser.get().id()); }
}

@Service
class NotificationService {
    record Notice(UUID id, String type, String message, boolean read, Instant createdAt) {}
    private final JdbcTemplate db;
    NotificationService(JdbcTemplate db) { this.db = db; }

    Page<Notice> list(UUID user, Page.Request page) {
        long total = db.queryForObject("SELECT count(*) FROM notifications WHERE user_id=?", Long.class, user);
        return page.of(db.query("SELECT * FROM notifications WHERE user_id=? ORDER BY created_at DESC, event_id LIMIT ? OFFSET ?",
            (r, n) -> new Notice(r.getObject("event_id", UUID.class), r.getString("type"), r.getString("message"),
                r.getTimestamp("read_at") != null, r.getTimestamp("created_at").toInstant()), user, page.size(), page.offset()), total);
    }

    /** Answers 404 for another user's notification, so its existence is not revealed. */
    void markRead(UUID id, UUID user) {
        int changed = db.update("UPDATE notifications SET read_at=COALESCE(read_at,now()) WHERE event_id=? AND user_id=?", id, user);
        if (changed == 0) throw Errors.notFound("Không tìm thấy thông báo");
    }
}

/** Turns learning events into in-app notifications. One event creates at most one notification (event_id PK). */
@Component
class NotificationHandler implements EventHandler {
    private final JdbcTemplate db;
    NotificationHandler(JdbcTemplate db) { this.db = db; }

    @Override public Set<String> types() {
        return Set.of(EventTypes.COURSE_PUBLISHED, EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED,
            EventTypes.COURSE_COMPLETED, EventTypes.ASSESSMENT_SUBMITTED, EventTypes.ASSESSMENT_GRADED);
    }

    private String title(UUID course) {
        var rows = db.queryForList("SELECT title FROM courses WHERE course_id=?", String.class, course);
        return rows.isEmpty() ? "(mã " + course + ")" : "\"" + rows.getFirst() + "\"";
    }

    private void notify(EventEnvelope e, UUID user, String message) {
        db.update("INSERT INTO notifications(event_id,user_id,type,message) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",
            e.eventId(), user, e.type(), message);
    }

    @Override public void handle(EventEnvelope e) {
        switch (e.type()) {
            case EventTypes.COURSE_PUBLISHED -> db.update("""
                INSERT INTO courses(course_id,title,instructor_id) VALUES (?,?,?)
                ON CONFLICT (course_id) DO UPDATE SET title=excluded.title""", e.uuid("courseId"), e.text("title"), e.uuid("instructorId"));
            case EventTypes.ENROLLMENT_CREATED ->
                notify(e, e.uuid("studentId"), "Bạn đã ghi danh khóa học " + title(e.uuid("courseId")));
            case EventTypes.ENROLLMENT_CANCELLED ->
                notify(e, e.uuid("studentId"), "FAILED".equals(e.text("reason"))
                    ? "Ghi danh không thành công, vui lòng ghi danh lại khóa học " + title(e.uuid("courseId"))
                    : "Bạn đã hủy ghi danh khóa học " + title(e.uuid("courseId")));
            case EventTypes.COURSE_COMPLETED ->
                notify(e, e.uuid("studentId"), "Chúc mừng! Bạn đã hoàn thành khóa học " + title(e.uuid("courseId")));
            case EventTypes.ASSESSMENT_SUBMITTED ->
                notify(e, e.uuid("instructorId"), "Có bài nộp mới cần chấm ở khóa học " + title(e.uuid("courseId")));
            case EventTypes.ASSESSMENT_GRADED -> notify(e, e.uuid("studentId"), "Kết quả bài kiểm tra: " + e.number("score") + " điểm");
            default -> { }
        }
    }
}
