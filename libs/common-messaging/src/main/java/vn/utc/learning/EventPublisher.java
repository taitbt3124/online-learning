package vn.utc.learning;

import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Writes an event in the caller's business transaction. */
@Service
public class EventPublisher {
    private final JdbcTemplate db;
    EventPublisher(JdbcTemplate db) { this.db = db; }

    public void publish(String type, UUID user, String message) {
        publish(type,user,message,null);
    }

    public void publish(String type, UUID user, String message, UUID subject) {
        String correlation = MDC.get("correlationId");
        if (correlation == null) correlation = UUID.randomUUID().toString();
        db.update("INSERT INTO outbox(id, routing_key, payload) VALUES (?,?,?)",
            UUID.randomUUID(), "learning." + type,
            user + "|" + correlation + "|" + message + "|" + (subject == null ? "" : subject));
    }
}
