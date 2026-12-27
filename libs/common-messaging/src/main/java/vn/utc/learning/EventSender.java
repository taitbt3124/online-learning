package vn.utc.learning;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/** Publishes one event and returns only after the broker confirmed it and routed it to a queue. */
@Component
class EventSender {
    private final RabbitTemplate rabbit;
    EventSender(RabbitTemplate rabbit) { this.rabbit = rabbit; rabbit.setMandatory(true); }

    void send(UUID id, String type, String body, String correlationId) throws Exception {
        var message = MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .setMessageId(id.toString())
            .setType(type)
            .setHeader("x-correlation-id", correlationId)
            .build();
        var correlation = new CorrelationData(id.toString());
        rabbit.send(EventTypes.EXCHANGE, type, message, correlation);
        var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
        if (!confirm.ack()) throw new IllegalStateException("Broker nacked event: " + confirm.reason());
        if (correlation.getReturned() != null) throw new IllegalStateException("No queue bound for routing key " + type);
    }
}
