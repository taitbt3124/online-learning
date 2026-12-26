package vn.utc.learning;

import java.util.*;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notification")
@ConditionalOnProperty(name="app.role", havingValue="notification")
class Notifications {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(Notifications.class);
    private final JdbcTemplate db;
    Notifications(JdbcTemplate db) { this.db=db; }
    @RabbitListener(queues="learning.notifications.v2")
    void receive(String payload) {
        var parts=payload.split(java.util.regex.Pattern.quote("|"),5);
        if(parts.length<4) throw new IllegalArgumentException("Sự kiện không hợp lệ");
        try {
            MDC.put("correlationId",parts[2]);
            LOG.info("Learning event received {}",parts[0]);
            db.update("INSERT INTO notifications(event_id,user_id,message) VALUES (?,?,?) ON CONFLICT DO NOTHING",UUID.fromString(parts[0]),UUID.fromString(parts[1]),parts[3]);
        } finally { MDC.remove("correlationId"); }
    }
    record Notice(UUID eventId,String message,boolean read) {}
    @PatchMapping("/{id}/read") void read(@PathVariable UUID id,@RequestParam UUID user) {
        int changed=db.update("UPDATE notifications SET read_at=COALESCE(read_at,now()) WHERE event_id=? AND user_id=?",id,user);
        if(changed==0) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
    }
    @GetMapping("/{user}") List<Notice> list(@PathVariable UUID user) {
        return db.query("SELECT * FROM notifications WHERE user_id=? ORDER BY created_at DESC",(r,n)->new Notice(r.getObject("event_id",UUID.class),r.getString("message"),r.getTimestamp("read_at")!=null),user);
    }
}
