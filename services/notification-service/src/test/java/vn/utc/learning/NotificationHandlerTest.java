package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class NotificationHandlerTest {
    private static final UUID STUDENT = UUID.randomUUID();
    private static final UUID INSTRUCTOR = UUID.randomUUID();
    private static final UUID COURSE = UUID.randomUUID();
    @Mock JdbcTemplate db;
    private NotificationHandler handler;

    @BeforeEach void setUp() { handler = new NotificationHandler(db); }

    private static EventEnvelope event(String type, Map<String, ?> payload) {
        return new EventEnvelope(UUID.randomUUID(), type, Instant.now(), "test", JsonMapper.shared().valueToTree(payload));
    }
    private void knownTitles(String... titles) {
        lenient().when(db.queryForList(contains("FROM courses"), eq(String.class), eq(COURSE))).thenReturn(List.of(titles));
    }
    private void sent(EventEnvelope event, UUID user, String message) {
        // ON CONFLICT DO NOTHING on the event id is what makes a redelivered event harmless.
        verify(db).update(contains("ON CONFLICT DO NOTHING"), eq(event.eventId()), eq(user), eq(event.type()), eq(message));
    }

    @ParameterizedTest
    @CsvSource({
        "enrollment.created, Bạn đã ghi danh khóa học",
        "enrollment.cancelled, Bạn đã hủy ghi danh khóa học",
        "course.completed, Chúc mừng! Bạn đã hoàn thành khóa học"
    })
    void tellsTheStudentAboutTheCourse(String type, String text) {
        knownTitles("Docker");
        var event = event(type, Map.of("studentId", STUDENT, "courseId", COURSE));
        handler.handle(event);
        sent(event, STUDENT, text + " \"Docker\"");
    }

    @Test void tellsTheStudentThatAnUndoneEnrollmentFailed() {
        knownTitles("Docker");
        var event = event("enrollment.cancelled", Map.of("studentId", STUDENT, "courseId", COURSE, "reason", "FAILED"));
        handler.handle(event);
        sent(event, STUDENT, "Ghi danh không thành công, vui lòng ghi danh lại khóa học \"Docker\"");
    }

    @Test void tellsTheInstructorNotTheStudentAboutASubmission() {
        knownTitles("Docker");
        var event = event("assessment.submitted", Map.of("studentId", STUDENT, "instructorId", INSTRUCTOR, "courseId", COURSE));
        handler.handle(event);
        sent(event, INSTRUCTOR, "Có bài nộp mới cần chấm ở khóa học \"Docker\"");
    }

    @Test void tellsTheStudentTheScore() {
        var event = event("assessment.graded", Map.of("studentId", STUDENT, "score", 90));
        handler.handle(event);
        sent(event, STUDENT, "Kết quả bài kiểm tra: 90 điểm");
    }

    @Test void usesTheCourseIdWhileTheTitleIsUnknown() {
        knownTitles();
        var event = event("enrollment.created", Map.of("studentId", STUDENT, "courseId", COURSE));
        handler.handle(event);
        sent(event, STUDENT, "Bạn đã ghi danh khóa học (mã " + COURSE + ")");
    }

    @Test void publishedCourseOnlyUpdatesTheTitle() {
        handler.handle(event("course.published", Map.of("courseId", COURSE, "title", "Docker", "instructorId", INSTRUCTOR)));
        verify(db).update(contains("INSERT INTO courses"), eq(COURSE), eq("Docker"), eq(INSTRUCTOR));
        verifyNoMoreInteractions(db);
    }

    /** The exception sends the message to retry and then to the dead letter queue. */
    @Test void rejectsAnEventWithoutItsStudent() {
        var event = event("assessment.graded", Map.of("score", 90));
        var error = assertThrows(IllegalArgumentException.class, () -> handler.handle(event));
        assertEquals("Missing field studentId in assessment.graded", error.getMessage());
        verifyNoInteractions(db);
    }
}
