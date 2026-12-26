package vn.utc.learning;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Single listener per service on {@code app.messaging.queue}. Parses the envelope, restores the Correlation ID,
 * skips duplicates via {@link ProcessedEventStore} and dispatches to {@link EventHandler}s in one transaction.
 * Exceptions trigger the broker retry policy (3 attempts) and then dead-lettering to {@code <queue>.dlq}.
 */
@Component
@ConditionalOnProperty(name = "app.messaging.queue")
class EventConsumer {
    private static final Logger LOG = LoggerFactory.getLogger(EventConsumer.class);
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final ProcessedEventStore processed;
    private final List<EventHandler> handlers;
    private final MeterRegistry meters;

    EventConsumer(ObjectMapper json, TransactionTemplate tx, ProcessedEventStore processed, List<EventHandler> handlers,
        ObjectProvider<MeterRegistry> meters) {
        this.json = json; this.tx = tx; this.processed = processed; this.handlers = handlers;
        this.meters = meters.getIfAvailable(io.micrometer.core.instrument.simple.SimpleMeterRegistry::new);
    }

    @RabbitListener(queues = "${app.messaging.queue}")
    void receive(Message message) throws IOException {
        EventEnvelope event = json.readValue(message.getBody(), EventEnvelope.class);
        if (event.eventId() == null || event.type() == null || event.payload() == null) {
            throw new IllegalArgumentException("Invalid event envelope");
        }
        MDC.put("correlationId", event.correlationId() == null ? "none" : event.correlationId());
        String outcome = "error";
        try {
            outcome = tx.execute(status -> {
                if (!processed.markIfNew(event.eventId())) return "duplicate";
                handlers.stream().filter(h -> h.types().contains(event.type())).forEach(h -> h.handle(event));
                return "processed";
            });
            LOG.info("Event {} type={} eventId={}", outcome, event.type(), event.eventId());
        } catch (RuntimeException error) {
            LOG.warn("Event handling failed type={} eventId={} reason={}", event.type(), event.eventId(), error.toString());
            throw error;
        } finally {
            meters.counter("events_consumed", "type", event.type(), "outcome", outcome).increment();
            MDC.remove("correlationId");
        }
    }
}
