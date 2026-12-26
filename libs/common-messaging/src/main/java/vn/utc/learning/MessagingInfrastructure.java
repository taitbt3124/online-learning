package vn.utc.learning;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;

@Configuration
class MessagingInfrastructure {
    @Bean TopicExchange events() { return new TopicExchange("learning.events", true, false); }
    private Queue workQueue(String name) {
        return QueueBuilder.durable(name).deadLetterExchange("").deadLetterRoutingKey(name+".dlq").build();
    }
    @Bean Queue notificationQueue() { return workQueue("learning.notifications.v2"); }
    @Bean Queue completionQueue() { return workQueue("learning.enrollment.completions.v2"); }
    @Bean Declarables deadLetters() {
        return new Declarables(new Queue("learning.notifications.v2.dlq",true),
            new Queue("learning.enrollment.completions.v2.dlq",true));
    }
    @Bean Declarables notificationBindings(@Qualifier("notificationQueue") Queue notificationQueue,TopicExchange events) {
        return new Declarables(
            BindingBuilder.bind(notificationQueue).to(events).with("learning.enrolled"),
            BindingBuilder.bind(notificationQueue).to(events).with("learning.cancelled"),
            BindingBuilder.bind(notificationQueue).to(events).with("learning.result"),
            BindingBuilder.bind(notificationQueue).to(events).with("learning.completed"));
    }
    @Bean Binding completionBinding(@Qualifier("completionQueue") Queue completionQueue,TopicExchange events) {
        return BindingBuilder.bind(completionQueue).to(events).with("learning.completed");
    }
}
