package vn.utc.learning;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class MessagingInfrastructure {
    /** Which queue receives which events (docs/events.md). */
    static final Map<String, List<String>> QUEUES = Map.of(
        "course.events", List.of(EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED),
        "enrollment.events", List.of(EventTypes.COURSE_PUBLISHED, EventTypes.COURSE_COMPLETED, EventTypes.ENROLLMENT_FAILED),
        "progress.events", List.of(EventTypes.COURSE_PUBLISHED, EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED),
        "assessment.events", List.of(EventTypes.COURSE_PUBLISHED, EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED),
        "notification.events", List.of(EventTypes.COURSE_PUBLISHED, EventTypes.ENROLLMENT_CREATED, EventTypes.ENROLLMENT_CANCELLED,
            EventTypes.COURSE_COMPLETED, EventTypes.ASSESSMENT_SUBMITTED, EventTypes.ASSESSMENT_GRADED));

    /**
     * Every service declares every queue, not only its own. RabbitMQ confirms an event as soon as one queue takes it,
     * so on a new broker a service that starts later would otherwise miss events sent before its queue existed.
     */
    @Bean
    Declarables eventTopology() {
        var events = new TopicExchange(EventTypes.EXCHANGE, true, false);
        var declarables = new ArrayList<Declarable>(List.of(events));
        QUEUES.forEach((name, keys) -> {
            var queue = QueueBuilder.durable(name).deadLetterExchange("").deadLetterRoutingKey(name + ".dlq").build();
            declarables.add(queue);
            declarables.add(QueueBuilder.durable(name + ".dlq").build());
            keys.forEach(key -> declarables.add(BindingBuilder.bind(queue).to(events).with(key)));
        });
        return new Declarables(declarables);
    }
}
