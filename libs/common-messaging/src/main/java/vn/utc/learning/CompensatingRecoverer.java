package vn.utc.learning;

import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs after the last failed attempt. Announces the failure when a handler asks for it, so that the service that
 * started the business step can undo it, and then dead-letters the message as before.
 * The announcement skips the outbox: a broken local database is a likely reason for the failure.
 */
@Component
class CompensatingRecoverer implements MessageRecoverer {
    private static final Logger LOG = LoggerFactory.getLogger(CompensatingRecoverer.class);
    private final ObjectMapper json;
    private final List<EventHandler> handlers;
    private final EventSender sender;
    private final MessageRecoverer deadLetter = new RejectAndDontRequeueRecoverer();

    CompensatingRecoverer(ObjectMapper json, List<EventHandler> handlers, EventSender sender) {
        this.json = json; this.handlers = handlers; this.sender = sender;
    }

    @Override public void recover(Message message, Throwable cause) {
        try {
            announceFailure(json.readValue(message.getBody(), EventEnvelope.class));
        } catch (Exception error) {
            // The message still reaches the DLQ, where an alert asks an operator to replay it.
            LOG.error("No compensation sent for messageId={} reason={}", message.getMessageProperties().getMessageId(), error.toString());
        } finally {
            MDC.remove("correlationId");
        }
        deadLetter.recover(message, cause);
    }

    private void announceFailure(EventEnvelope event) throws Exception {
        if (event.type() == null || event.payload() == null) return;
        if (event.correlationId() != null) MDC.put("correlationId", event.correlationId());
        var failure = handlers.stream().filter(h -> h.types().contains(event.type())).map(h -> h.compensation(event))
            .filter(Objects::nonNull).findFirst();
        if (failure.isEmpty()) return;
        var sent = failure.get();
        sender.send(sent.eventId(), sent.type(), json.writeValueAsString(sent), sent.correlationId());
        LOG.warn("Compensation requested type={} eventId={} failedEventId={}", sent.type(), sent.eventId(), event.eventId());
    }
}
