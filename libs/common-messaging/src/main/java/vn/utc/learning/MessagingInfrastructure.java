package vn.utc.learning;

import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class MessagingInfrastructure {
    @Bean TopicExchange events() { return new TopicExchange(EventTypes.EXCHANGE, true, false); }

    /** Declares this service's queue, its dead-letter queue and the bindings listed in app.messaging.bindings. */
    @Bean
    @ConditionalOnProperty(name = "app.messaging.queue")
    Declarables consumerQueue(TopicExchange events, @Value("${app.messaging.queue}") String name,
        @Value("${app.messaging.bindings}") List<String> keys) {
        var queue = QueueBuilder.durable(name).deadLetterExchange("").deadLetterRoutingKey(name + ".dlq").build();
        var declarables = new ArrayList<Declarable>(List.of(queue, QueueBuilder.durable(name + ".dlq").build()));
        keys.forEach(key -> declarables.add(BindingBuilder.bind(queue).to(events).with(key.strip())));
        return new Declarables(declarables);
    }
}
