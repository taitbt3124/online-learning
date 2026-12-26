package vn.utc.learning;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/** Starts the whole service against real PostgreSQL and RabbitMQ containers, one pair per test JVM. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"DB_USER=unused", "DB_PASSWORD=unused", "RABBIT_PASSWORD=unused", "app.outbox.delay=100"})
public abstract class IntegrationTest {
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");
    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");

    static {
        POSTGRES.start();
        RABBIT.start();
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcTemplate db;
    @Autowired protected ObjectMapper json;
    @Autowired(required = false) protected RabbitTemplate rabbit;

    /** Authenticates a request as the given user, the way a verified token would. */
    protected static RequestPostProcessor as(String role, UUID id) {
        return jwt().jwt(j -> j.subject(id.toString()).claim("role", role).claim("name", "Người dùng " + role))
            .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    protected ResultActions send(MockHttpServletRequestBuilder request, String role, UUID id, Object body) throws Exception {
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(role == null ? request : request.with(as(role, id)));
    }

    protected JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** Publishes an event the way another service would and returns its ID. */
    protected UUID publish(String type, Map<String, ?> payload) throws Exception {
        UUID id = UUID.randomUUID();
        publish(id, type, payload);
        return id;
    }

    protected void publish(UUID id, String type, Map<String, ?> payload) throws Exception {
        publishRaw(type, json.writeValueAsBytes(Map.of("eventId", id, "type", type, "occurredAt", Instant.now().toString(),
            "correlationId", UUID.randomUUID(), "payload", payload)));
    }

    protected void publishRaw(String type, byte[] body) {
        rabbit.send("learning.events", type, MessageBuilder.withBody(body).setContentType("application/json").build());
    }

    protected int count(String sql, Object... args) { return db.queryForObject("SELECT count(*) FROM " + sql, Integer.class, args); }

    /** Runs the same action in several threads at once and returns all results. */
    protected static <T> List<T> concurrently(int threads, Callable<T> action) throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = java.util.stream.IntStream.range(0, threads).mapToObj(i -> pool.submit(() -> {
                start.await();
                return action.call();
            })).toList();
            start.countDown();
            var results = new java.util.ArrayList<T>();
            for (var future : futures) results.add(future.get());
            return results;
        }
    }
}
