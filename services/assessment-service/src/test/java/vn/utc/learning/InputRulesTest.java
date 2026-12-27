package vn.utc.learning;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class InputRulesTest {
    @Test void trimsAndLimitsText() {
        assertEquals("Bài học", ApiSupport.text("  Bài học  ", 20, "Tên"));
        assertThrows(ResponseStatusException.class, () -> ApiSupport.text("  ", 20, "Tên"));
        assertThrows(ResponseStatusException.class, () -> ApiSupport.text("12345", 4, "Tên"));
    }
    @Test void requiresDistinctNonBlankChoices() {
        assertEquals(List.of("A","B"), ApiSupport.options(List.of(" A ","B")));
        assertThrows(ResponseStatusException.class, () -> ApiSupport.options(List.of("","B")));
        assertThrows(ResponseStatusException.class, () -> ApiSupport.options(List.of("A"," a ")));
        assertThrows(ResponseStatusException.class, () -> ApiSupport.options(List.of("A")));
    }
    @Test void acceptsUpToTenChoices() {
        var ten = java.util.stream.IntStream.range(0, 10).mapToObj(i -> "Lựa chọn " + i).toList();
        assertEquals(ten, ApiSupport.options(ten));
        var eleven = new java.util.ArrayList<>(ten);
        eleven.add("Thừa");
        assertThrows(ResponseStatusException.class, () -> ApiSupport.options(eleven));
    }
}
