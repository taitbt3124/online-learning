package vn.utc.learning;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GradingTest {
    @Test void gradesCorrectAndIncorrectAnswers() {
        assertEquals(100,Grading.score(1,1,3));
        assertEquals(0,Grading.score(1,0,3));
    }
    @Test void rejectsOutOfRangeAnswers() {
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->Grading.score(1,3,3));
    }
}
