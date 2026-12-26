package vn.utc.learning;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Records handled event IDs in the consumer's transaction so redelivered events are skipped. */
@Component
public class ProcessedEventStore {
    private final JdbcTemplate db;
    ProcessedEventStore(JdbcTemplate db) { this.db = db; }

    /** Returns false when the event was already processed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markIfNew(UUID eventId) {
        return db.update("INSERT INTO processed_events(event_id) VALUES (?) ON CONFLICT DO NOTHING", eventId) == 1;
    }
}
