package vn.utc.learning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appends an event to the outbox inside the caller's transaction, so the event exists
 * if and only if the business change commits. {@link OutboxRelay} sends it later.
 */
@Component
public class OutboxWriter {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    OutboxWriter(JdbcTemplate db, ObjectMapper json) { this.db = db; this.json = json; }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID append(String type, Map<String, ?> payload) {
        UUID id = UUID.randomUUID();
        String correlation = MDC.get("correlationId");
        if (correlation == null) correlation = UUID.randomUUID().toString();
        var envelope = new EventEnvelope(id, type, Instant.now(), correlation, json.valueToTree(payload));
        try {
            db.update("INSERT INTO outbox(id, type, routing_key, payload, correlation_id) VALUES (?,?,?,?,?)",
                id, type, type, json.writeValueAsString(envelope), correlation);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialise event " + type, e);
        }
        return id;
    }
}
