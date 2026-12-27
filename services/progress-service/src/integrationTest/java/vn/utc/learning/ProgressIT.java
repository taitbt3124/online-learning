package vn.utc.learning;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProgressIT extends IntegrationTest {
    private final UUID student = UUID.randomUUID();
    private final UUID course = UUID.randomUUID();
    private final UUID teacher = UUID.randomUUID();
    private final List<UUID> lessons = List.of(UUID.randomUUID(), UUID.randomUUID());

    @BeforeEach void courseWithLearner() throws Exception {
        publish("course.published", Map.of("courseId", course, "instructorId", teacher, "title", "Khóa", "lessonIds", lessons));
        enrollment("enrollment.created", 1);
        await().until(() -> count("course_lessons WHERE course_id=?", course) == 2 && EnrollmentProjection.isActive(db, student, course));
    }

    private void enrollment(String type, int version) throws Exception {
        publish(type, Map.of("studentId", student, "courseId", course, "version", version));
    }
    private int complete(UUID lesson) throws Exception {
        return send(put("/api/v1/progress/lessons/" + lesson + "/complete"), "STUDENT", student, null).andReturn().getResponse().getStatus();
    }

    @Test void lastTwoLessonsInParallelEmitOneCompletion() throws Exception {
        var remaining = new ConcurrentLinkedQueue<>(List.of(lessons.get(0), lessons.get(1), lessons.get(0), lessons.get(1)));
        assertEquals(List.of(200, 200, 200, 200), concurrently(4, () -> complete(remaining.poll())));
        assertEquals(2, count("progress WHERE user_id=?", student));
        assertEquals(1, count("outbox WHERE type='course.completed' AND payload LIKE ?", "%" + student + "%"));
        send(get("/api/v1/progress/courses/" + course), "STUDENT", student, null).andExpect(jsonPath("$.percent").value(100.0));
        send(get("/api/v1/progress/courses/" + course + "/report"), "INSTRUCTOR", teacher, null).andExpect(jsonPath("$.averagePercent").value(100.0));
        send(get("/api/v1/progress/courses/" + course + "/report"), "INSTRUCTOR", UUID.randomUUID(), null).andExpect(status().isForbidden());
    }

    @Test void ignoresOlderEventsThatArriveLate() throws Exception {
        enrollment("enrollment.cancelled", 4);
        await().until(() -> !EnrollmentProjection.isActive(db, student, course));
        UUID late = UUID.randomUUID();
        publish(late, "enrollment.created", Map.of("studentId", student, "courseId", course, "version", 3));
        await().until(() -> count("processed_events WHERE event_id=?", late) == 1);
        assertFalse(EnrollmentProjection.isActive(db, student, course));
        assertEquals(403, complete(lessons.getFirst()));
        assertEquals(404, complete(UUID.randomUUID()));
    }

    @Test void asksToUndoAnEnrollmentItCannotStore() throws Exception { assertFailedEnrollmentIsAnnounced("progress.events"); }
}
