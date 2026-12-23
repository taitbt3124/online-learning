package vn.utc.learning;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class Infrastructure {
    @Bean TopicExchange events() { return new TopicExchange("learning.events", true, false); }
    @Bean
    @ConditionalOnProperty(name="app.role", havingValue="notification")
    Queue notificationQueue() { return new Queue("learning.notifications", true); }
    @Bean
    @ConditionalOnProperty(name="app.role", havingValue="notification")
    Binding notificationsBinding(Queue notificationQueue, TopicExchange events) {
        return BindingBuilder.bind(notificationQueue).to(events).with("learning.#");
    }
    @Bean RestClient.Builder restBuilder() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory).requestInterceptor((request, body, execution) -> {
            String id = MDC.get("correlationId");
            if (id != null) request.getHeaders().set("X-Correlation-ID", id);
            return execution.execute(request, body);
        });
    }
}

@Component
class CorrelationFilter extends OncePerRequestFilter {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(CorrelationFilter.class);
    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
        throws ServletException, IOException {
        String id = req.getHeader("X-Correlation-ID");
        try { id = UUID.fromString(id == null ? "" : id).toString(); }
        catch (IllegalArgumentException e) { id = UUID.randomUUID().toString(); }
        MDC.put("correlationId", id);
        res.setHeader("X-Correlation-ID", id);
        long started = System.nanoTime();
        try { chain.doFilter(req, res); } finally {
            if (!req.getRequestURI().startsWith("/actuator/")) LOG.info("request method={} path={} status={} durationMs={}", req.getMethod(),
                req.getRequestURI(), res.getStatus(), (System.nanoTime()-started)/1_000_000);
            MDC.remove("correlationId");
        }
    }
}

record LearningEvent(UUID eventId, UUID userId, String message, String correlationId) {}
@Service
class EventPublisher {
    private final RabbitTemplate rabbit;
    EventPublisher(RabbitTemplate rabbit) { this.rabbit = rabbit; }
    void publish(String type, UUID user, String message) {
        var event = new LearningEvent(UUID.randomUUID(), user, message, MDC.get("correlationId"));
        rabbit.convertAndSend("learning.events", "learning." + type, event.eventId()+"|"+user+"|"+event.correlationId()+"|"+message);
    }
}
