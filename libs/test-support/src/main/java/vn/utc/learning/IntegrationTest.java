package vn.utc.learning;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Assertions;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** Starts the whole service against real PostgreSQL and RabbitMQ containers, one pair per test JVM. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"DB_USER=unused", "DB_PASSWORD=unused", "RABBIT_PASSWORD=unused", "app.outbox.delay=100"})
public abstract class IntegrationTest {
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");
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

    /** Makes the service's database refuse one learner, then checks that the failed enrollment is announced and dead-lettered. */
    protected void assertFailedEnrollmentIsAnnounced(String queue) throws Exception {
        UUID student = UUID.randomUUID(), course = UUID.randomUUID();
        var admin = new RabbitAdmin(rabbit);
        var announced = admin.declareQueue();
        admin.declareBinding(BindingBuilder.bind(announced).to(new TopicExchange("learning.events")).with("enrollment.failed"));
        db.execute("ALTER TABLE active_enrollments ADD CONSTRAINT refuse_learner CHECK (student_id <> '" + student + "') NOT VALID");
        try {
            publish("enrollment.created", Map.of("studentId", student, "courseId", course, "version", 3));
            var message = rabbit.receive(announced.getName(), 20_000);
            Assertions.assertNotNull(message, "enrollment.failed was not sent");
            JsonNode payload = json.readTree(message.getBody()).get("payload");
            Assertions.assertEquals(student.toString(), payload.get("studentId").asString());
            Assertions.assertEquals(course.toString(), payload.get("courseId").asString());
            Assertions.assertEquals(3, payload.get("version").asInt());
            Assertions.assertNotNull(rabbit.receive(queue + ".dlq", 5_000), "the message must also reach the DLQ");
        } finally {
            db.execute("ALTER TABLE active_enrollments DROP CONSTRAINT refuse_learner");
        }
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
