package vn.utc.learning;

import java.util.UUID;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name="app.outbox.enabled", havingValue="true")
class OutboxScheduling {}

@Component
@ConditionalOnProperty(name="app.outbox.enabled", havingValue="true")
class OutboxRelay {
    private final JdbcTemplate db;
    private final RabbitTemplate rabbit;
    OutboxRelay(JdbcTemplate db, RabbitTemplate rabbit) { this.db=db; this.rabbit=rabbit; }
    record Pending(UUID id, String key, String payload) {}

    @Scheduled(fixedDelayString="${app.outbox.delay:1000}")
    @Transactional
    public void publishPending() {
        var rows=db.query("""
            SELECT id, routing_key, payload FROM outbox
            WHERE sent_at IS NULL ORDER BY created_at LIMIT 20 FOR UPDATE SKIP LOCKED
            """, (r,n)->new Pending(r.getObject("id",UUID.class),r.getString("routing_key"),r.getString("payload")));
        for (var row: rows) {
            rabbit.invoke(ops -> {
                ops.convertAndSend("learning.events", row.key(), row.id()+"|"+row.payload());
                ops.waitForConfirmsOrDie(5000);
                return null;
            });
            db.update("UPDATE outbox SET sent_at=now() WHERE id=?",row.id());
        }
    }
}
