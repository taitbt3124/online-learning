package vn.utc.learning;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitAdmin;

class NotificationIT extends IntegrationTest {
    private final UUID student = UUID.randomUUID();

    @Test void redeliveredEventCreatesOneNotification() throws Exception {
        UUID event = UUID.randomUUID();
        var payload = Map.of("studentId", student, "submissionId", UUID.randomUUID(), "score", 90);
        publish(event, "assessment.graded", payload);
        publish(event, "assessment.graded", payload);
        publish("enrollment.created", Map.of("studentId", student, "courseId", UUID.randomUUID(), "version", 1));
        await().until(() -> count("notifications WHERE user_id=? AND type='enrollment.created'", student) == 1);
        assertEquals(1, count("notifications WHERE event_id=?", event));
        send(get("/api/v1/notifications/me"), "STUDENT", student, null).andExpect(jsonPath("$.total").value(2));
        send(get("/api/v1/notifications/me"), null, null, null).andExpect(status().isUnauthorized());
        send(patch("/api/v1/notifications/" + event + "/read"), "STUDENT", UUID.randomUUID(), null).andExpect(status().isNotFound());
        send(patch("/api/v1/notifications/" + event + "/read"), "STUDENT", student, null).andExpect(status().isNoContent());
    }

    @Test void brokenMessageGoesToTheDeadLetterQueue() {
        publishRaw("assessment.graded", "{hỏng".getBytes());
        var admin = new RabbitAdmin(rabbit);
        await().atMost(Duration.ofSeconds(20)).until(() -> admin.getQueueInfo("notification.events.dlq").getMessageCount() == 1);
    }
}
