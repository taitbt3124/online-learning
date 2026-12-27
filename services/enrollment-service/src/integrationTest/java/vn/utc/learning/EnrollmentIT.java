package vn.utc.learning;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class EnrollmentIT extends IntegrationTest {
    @MockitoBean CourseClient courses;
    private final UUID student = UUID.randomUUID();
    private final UUID course = UUID.randomUUID();
    private final UUID teacher = UUID.randomUUID();

    @BeforeEach void publishedCourse() {
        when(courses.getCourse(any())).thenReturn(new CourseClient.CourseSummary(course, "Khóa", teacher, "PUBLISHED"));
    }

    private int enroll() throws Exception {
        return send(post("/api/v1/enrollments"), "STUDENT", student, Map.of("courseId", course)).andReturn().getResponse().getStatus();
    }
    private int events(String type) { return count("outbox WHERE type=? AND payload LIKE ?", type, "%" + student + "%"); }

    @Test void parallelRequestsCreateOneEnrollmentAndOneEvent() throws Exception {
        var results = concurrently(8, this::enroll);
        assertEquals(1, results.stream().filter(s -> s == 201).count());
        assertEquals(7, results.stream().filter(s -> s == 200).count());
        assertEquals(1, count("enrollments WHERE user_id=?", student));
        assertEquals(1, events("enrollment.created"));
    }

    @Test void cancelAndRenewRaiseTheVersion() throws Exception {
        enroll();
        UUID id = db.queryForObject("SELECT id FROM enrollments WHERE user_id=?", UUID.class, student);
        send(delete("/api/v1/enrollments/" + id), "STUDENT", UUID.randomUUID(), null).andExpect(status().isForbidden());
        send(delete("/api/v1/enrollments/" + id), "STUDENT", student, null).andExpect(status().isNoContent());
        send(delete("/api/v1/enrollments/" + id), "STUDENT", student, null).andExpect(status().isNoContent());
        assertEquals(1, events("enrollment.cancelled"));
        assertEquals(201, enroll());
        assertEquals(3, db.queryForObject("SELECT version FROM enrollments WHERE id=?", Integer.class, id));
        assertEquals(2, events("enrollment.created"));
    }

    @Test void completionEventClosesTheEnrollment() throws Exception {
        enroll();
        publish("course.completed", Map.of("studentId", student, "courseId", course));
        await().untilAsserted(() -> send(get("/api/v1/enrollments/me"), "STUDENT", student, null)
            .andExpect(jsonPath("$[0].status").value("COMPLETED")));
        String id = db.queryForObject("SELECT id::text FROM enrollments WHERE user_id=?", String.class, student);
        send(delete("/api/v1/enrollments/" + id), "STUDENT", student, null).andExpect(status().isConflict());
        publish("course.published", Map.of("courseId", course, "instructorId", teacher, "title", "Khóa"));
        await().untilAsserted(() -> send(get("/api/v1/enrollments/courses/" + course), "INSTRUCTOR", teacher, null)
            .andExpect(jsonPath("$.total").value(1)));
        send(get("/api/v1/enrollments/courses/" + course), "INSTRUCTOR", UUID.randomUUID(), null).andExpect(status().isForbidden());
        send(get("/api/v1/enrollments/courses/" + course + "/stats"), "ADMIN", UUID.randomUUID(), null).andExpect(jsonPath("$.completed").value(1));
    }

    @Test void failureInAnotherServiceUndoesTheEnrollment() throws Exception {
        enroll();
        var failure = Map.of("studentId", student, "courseId", course, "version", 1);
        publish("enrollment.failed", failure);
        await().untilAsserted(() -> send(get("/api/v1/enrollments/me"), "STUDENT", student, null)
            .andExpect(jsonPath("$[0].status").value("CANCELLED")));
        assertEquals(1, count("outbox WHERE type='enrollment.cancelled' AND payload LIKE ? AND payload LIKE ?",
            "%" + student + "%", "%\"reason\":\"FAILED\"%"));
        assertEquals(201, enroll());
        UUID late = UUID.randomUUID();
        publish(late, "enrollment.failed", failure);
        await().until(() -> count("processed_events WHERE event_id=?", late) == 1);
        assertEquals(1, count("enrollments WHERE user_id=? AND active", student), "a late failure must not undo the renewed enrollment");
        assertEquals(1, events("enrollment.cancelled"));
    }
}
