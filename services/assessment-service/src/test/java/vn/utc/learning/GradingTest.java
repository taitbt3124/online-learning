package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class GradingTest {
    private static final UUID ESSAY = UUID.randomUUID();
    private static final Grading.Key FIRST = new Grading.Key(UUID.randomUUID(), "MCQ", 0, 2);
    private static final Grading.Key SECOND = new Grading.Key(UUID.randomUUID(), "MCQ", 1, 2);
    private static final Grading.Key TEXT = new Grading.Key(ESSAY, "ESSAY", -1, 0);

    @Test void scoresMultipleChoiceQuestions() {
        assertEquals(1001, Grading.grade(List.of(FIRST, SECOND), List.of(0, 0), Map.of()).autoPoints());
        assertEquals(200, Grading.grade(List.of(FIRST, SECOND), List.of(0, 1), Map.of()).autoPoints());
        assertFalse(Grading.grade(List.of(FIRST), List.of(0), Map.of()).pending());
    }

    @Test void leavesEssaysForTheInstructor() {
        var score = Grading.grade(List.of(FIRST, TEXT), Arrays.asList(0, null), Map.of(ESSAY, " Bài làm "));
        assertTrue(score.pending());
        assertEquals(Map.of(ESSAY, "Bài làm"), score.essays());
        assertEquals(100, score.autoPoints());
    }

    @Test void averagesAndRounds() {
        assertEquals(50, Grading.average(100, 2));
        assertEquals(67, Grading.average(200, 3));
    }

    @Test void rejectsIncompleteOrInvalidAnswers() {
        rejects(List.of(FIRST, SECOND), List.of(0), Map.of());
        rejects(List.of(FIRST), List.of(2), Map.of());
        rejects(List.of(FIRST), List.of(-1), Map.of());
        rejects(List.of(TEXT), Arrays.asList((Integer) null), Map.of());
        rejects(List.of(FIRST), List.of(0), Map.of(UUID.randomUUID(), "lạ"));
        rejects(List.of(), List.of(), Map.of());
    }

    private static void rejects(List<Grading.Key> keys, List<Integer> answers, Map<UUID, String> essays) {
        assertThrows(ResponseStatusException.class, () -> Grading.grade(keys, answers, essays));
    }
}
