package vn.utc.learning;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AssessmentIT extends IntegrationTest {
    private static final Map<String, Object> MCQ = Map.of("question", "Chọn", "options", List.of("A", "B"), "correctIndex", 0);
    private static final Map<String, Object> ESSAY = Map.of("question", "Trình bày", "type", "ESSAY");
    private final UUID student = UUID.randomUUID();
    private final UUID course = UUID.randomUUID();
    private final UUID teacher = UUID.randomUUID();

    @BeforeEach void courseWithLearner() throws Exception {
        publish("course.published", Map.of("courseId", course, "instructorId", teacher, "title", "Khóa", "lessonIds", List.of()));
        publish("enrollment.created", Map.of("studentId", student, "courseId", course, "version", 1));
        await().until(() -> count("published_courses WHERE course_id=?", course) == 1 && EnrollmentProjection.isActive(db, student, course));
    }

    private JsonNode quiz(Object... questions) throws Exception {
        var in = Map.of("courseId", course, "title", "Quiz", "questions", List.of(questions));
        send(post("/api/v1/quizzes"), "INSTRUCTOR", UUID.randomUUID(), in).andExpect(status().isForbidden());
        return body(send(post("/api/v1/quizzes"), "INSTRUCTOR", teacher, in).andExpect(status().isCreated())
            .andExpect(jsonPath("$.questions[0].correctIndex").doesNotExist()));
    }

    private ResultActions submit(JsonNode quiz, UUID user, UUID key, Object answers, Object essays) throws Exception {
        return send(post("/api/v1/quizzes/" + quiz.get("id").asString() + "/submissions").header("Idempotency-Key", key), "STUDENT", user,
            Map.of("answers", answers, "essays", essays));
    }

    @Test void parallelSubmissionsWithOneKeyAreGradedOnce() throws Exception {
        var quiz = quiz(MCQ);
        UUID key = UUID.randomUUID();
        var results = concurrently(6, () -> submit(quiz, student, key, List.of(0), Map.of()).andReturn().getResponse().getStatus());
        assertEquals(1, results.stream().filter(s -> s == 201).count());
        assertEquals(5, results.stream().filter(s -> s == 200).count());
        assertEquals(1, count("quiz_submissions WHERE student_id=?", student));
        assertEquals(1, count("outbox WHERE type='assessment.graded' AND payload LIKE ?", "%" + student + "%"));
        submit(quiz, student, key, List.of(1), Map.of()).andExpect(status().isConflict());
        submit(quiz, UUID.randomUUID(), key, List.of(0), Map.of()).andExpect(status().isForbidden());
    }

    @Test void fourChoicesWithTheLastOneCorrect() throws Exception {
        var quiz = quiz(Map.of("question", "Chọn", "options", List.of("A", "B", "C", "D"), "correctIndex", 3));
        submit(quiz, student, UUID.randomUUID(), List.of(3), Map.of()).andExpect(jsonPath("$.score").value(100));
        submit(quiz, student, UUID.randomUUID(), List.of(2), Map.of()).andExpect(jsonPath("$.score").value(0));
        submit(quiz, student, UUID.randomUUID(), List.of(4), Map.of()).andExpect(status().isBadRequest());
    }

    @Test void essaysAreGradedByTheOwnerAndCanBeRegraded() throws Exception {
        var quiz = quiz(MCQ, ESSAY);
        String question = quiz.at("/questions/1/id").asString();
        var sent = body(submit(quiz, student, UUID.randomUUID(), Arrays.asList(1, null), Map.of(question, "Bài làm"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING_GRADING")));
        String path = "/api/v1/submissions/" + sent.get("id").asString();
        send(put(path + "/grade"), "INSTRUCTOR", UUID.randomUUID(), grade(question, 80)).andExpect(status().isForbidden());
        send(put(path + "/grade"), "INSTRUCTOR", teacher, grade(question, 101)).andExpect(status().isBadRequest());
        send(put(path + "/grade"), "INSTRUCTOR", teacher, Map.of("grades", List.of())).andExpect(status().isBadRequest());
        send(put(path + "/grade"), "INSTRUCTOR", teacher, grade(question, 80)).andExpect(jsonPath("$.score").value(40));
        send(put(path + "/grade"), "ADMIN", UUID.randomUUID(), grade(question, 100)).andExpect(jsonPath("$.score").value(50));
        send(get(path), "STUDENT", student, null).andExpect(jsonPath("$.essays[0].score").value(100));
        send(get(path), "STUDENT", UUID.randomUUID(), null).andExpect(status().isForbidden());
        assertEquals(1, count("outbox WHERE type='assessment.submitted' AND payload LIKE ?", "%" + student + "%"));
        send(get("/api/v1/quizzes/" + quiz.get("id").asString() + "/stats"), "INSTRUCTOR", teacher, null)
            .andExpect(jsonPath("$.average").value(50.0));
    }

    private static Map<String, Object> grade(String question, int score) {
        return Map.of("grades", List.of(Map.of("questionId", question, "score", score, "feedback", "Nhận xét")));
    }

    @Test void asksToUndoAnEnrollmentItCannotStore() throws Exception { assertFailedEnrollmentIsAnnounced("assessment.events"); }
}
