package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ProgressServiceTest {
    @Test void calculatesPercent() {
        assertEquals(0, ProgressService.percent(0, 0));
        assertEquals(50, ProgressService.percent(1, 2));
        assertEquals(100, ProgressService.percent(3, 2));
    }
}
