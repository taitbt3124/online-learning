package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class EnrollmentServiceTest {
    private static final UUID STUDENT = UUID.randomUUID();
    private static final UUID COURSE = UUID.randomUUID();
    @Mock EnrollmentStore store;
    @Mock CourseClient courses;
    @Mock JdbcTemplate db;
    private EnrollmentService service;

    @BeforeEach void setUp() { service = new EnrollmentService(store, courses, db); }

    private static Enrollment enrollment(String status) { return new Enrollment(UUID.randomUUID(), STUDENT, COURSE, status); }
    private void courseIs(String status) {
        when(courses.getCourse(COURSE)).thenReturn(new CourseClient.CourseSummary(COURSE, "Khóa", UUID.randomUUID(), status));
    }

    @Test void returnsTheExistingEnrollmentWithoutCallingCourseService() {
        var existing = enrollment("ACTIVE");
        when(store.find(STUDENT, COURSE)).thenReturn(existing);
        var result = service.enroll(STUDENT, COURSE);
        assertEquals(existing, result.enrollment());
        assertFalse(result.created());
        verifyNoInteractions(courses);
    }

    @Test void renewsACancelledEnrollment() {
        when(store.find(STUDENT, COURSE)).thenReturn(enrollment("CANCELLED"));
        courseIs("PUBLISHED");
        when(store.activate(STUDENT, COURSE)).thenReturn(new EnrollmentService.Result(enrollment("ACTIVE"), true));
        assertTrue(service.enroll(STUDENT, COURSE).created());
    }

    @Test void refusesADraft() {
        courseIs("DRAFT");
        var error = assertThrows(ResponseStatusException.class, () -> service.enroll(STUDENT, COURSE));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(store, never()).activate(any(), any());
    }

    @Test void writesNothingWhenCourseServiceIsDown() {
        when(courses.getCourse(COURSE)).thenThrow(new ResourceAccessException("timeout"));
        assertThrows(ResourceAccessException.class, () -> service.enroll(STUDENT, COURSE));
        verify(store, never()).activate(any(), any());
    }
}
