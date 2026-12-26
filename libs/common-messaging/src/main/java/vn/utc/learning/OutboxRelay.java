package vn.utc.learning;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.outbox.enabled", havingValue = "true")
class OutboxScheduling {}

/**
 * Sends pending outbox rows to RabbitMQ. A row is marked sent only after the broker confirms it and did not
 * return it as unroutable (mandatory flag). Failed rows are retried with exponential backoff, capped at 5 min.
 * A crash between confirm and the update can resend a row, so consumers must be idempotent.
 */
@Component
@ConditionalOnProperty(name = "app.outbox.enabled", havingValue = "true")
class OutboxRelay {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);
    private final JdbcTemplate db;
    private final RabbitTemplate rabbit;
    private final TransactionTemplate tx;
    private final Counter published, failed;

    OutboxRelay(JdbcTemplate db, RabbitTemplate rabbit, TransactionTemplate tx, ObjectProvider<MeterRegistry> registry) {
        this.db = db; this.rabbit = rabbit; this.tx = tx;
        rabbit.setMandatory(true);
        MeterRegistry meters = registry.getIfAvailable(io.micrometer.core.instrument.simple.SimpleMeterRegistry::new);
        published = Counter.builder("outbox_published_events").description("Events confirmed by the broker").register(meters);
        failed = Counter.builder("outbox_failed_attempts").description("Failed publish attempts").register(meters);
        Gauge.builder("outbox_pending_events", this, OutboxRelay::pending)
            .description("Outbox rows not yet confirmed by the broker").register(meters);
    }

    record Pending(UUID id, String key, String payload, String correlation, int attempts) {}

    double pending() {
        try {
            Integer count = db.queryForObject("SELECT count(*) FROM outbox WHERE sent_at IS NULL", Integer.class);
            return count == null ? 0 : count;
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    @Scheduled(fixedDelayString = "${app.outbox.delay:500}")
    public void publishPending() {
        tx.executeWithoutResult(status -> {
            var rows = db.query("""
                SELECT id, routing_key, payload, correlation_id, attempts FROM outbox
                WHERE sent_at IS NULL AND next_attempt_at <= now()
                ORDER BY created_at LIMIT 50 FOR UPDATE SKIP LOCKED
                """, (r, n) -> new Pending(r.getObject("id", UUID.class), r.getString("routing_key"),
                    r.getString("payload"), r.getString("correlation_id"), r.getInt("attempts")));
            rows.forEach(this::publish);
        });
    }

    private void publish(Pending row) {
        if (row.correlation() != null) MDC.put("correlationId", row.correlation());
        try {
            send(row);
            db.update("UPDATE outbox SET sent_at = now(), last_error = NULL WHERE id = ?", row.id());
            published.increment();
            LOG.info("Event published type={} eventId={}", row.key(), row.id());
        } catch (Exception error) {
            failed.increment();
            String reason = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            db.update("""
                UPDATE outbox SET attempts = attempts + 1, last_error = ?,
                  next_attempt_at = now() + make_interval(secs => least(300, power(2, attempts)))
                WHERE id = ?""", reason.length() > 500 ? reason.substring(0, 500) : reason, row.id());
            LOG.warn("Event publish failed type={} eventId={} attempt={} reason={}", row.key(), row.id(),
                row.attempts() + 1, reason);
        } finally {
            MDC.remove("correlationId");
        }
    }

    private void send(Pending row) throws Exception {
        var message = MessageBuilder.withBody(row.payload().getBytes(StandardCharsets.UTF_8))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .setMessageId(row.id().toString())
            .setType(row.key())
            .setHeader("x-correlation-id", row.correlation())
            .build();
        var correlation = new CorrelationData(row.id().toString());
        rabbit.send(EventTypes.EXCHANGE, row.key(), message, correlation);
        var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
        if (!confirm.isAck()) throw new IllegalStateException("Broker nacked event: " + confirm.getReason());
        if (correlation.getReturned() != null) {
            throw new IllegalStateException("No queue bound for routing key " + row.key());
        }
    }
}
