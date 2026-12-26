package vn.utc.learning;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class QuizGradingTest {
    @Test void scoresMultipleQuestions() {
        assertEquals(50,QuizService.grade(List.of(0,1),List.of(0,0),List.of(2,2)));
        assertEquals(100,QuizService.grade(List.of(0,1),List.of(0,1),List.of(2,2)));
    }
    @Test void rejectsIncompleteOrInvalidAnswers() {
        assertThrows(ResponseStatusException.class,()->QuizService.grade(List.of(0,1),List.of(0),List.of(2,2)));
        assertThrows(ResponseStatusException.class,()->QuizService.grade(List.of(0),List.of(2),List.of(2)));
    }
}
