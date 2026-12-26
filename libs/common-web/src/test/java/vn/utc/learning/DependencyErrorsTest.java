package vn.utc.learning;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.ResourceAccessException;

class DependencyErrorsTest {
    @RestController static class Sample {
        @GetMapping("/rule") void rule() { throw Errors.rule("Khóa học cần bài học"); }
        @GetMapping("/forbidden") void forbidden() { throw Errors.forbidden("Không phải chủ khóa"); }
        @GetMapping("/duplicate") void duplicate() { throw new DataIntegrityViolationException("dup"); }
        @GetMapping("/down") void down() { throw new ResourceAccessException("timeout"); }
        @GetMapping("/header") void header(@RequestHeader("Idempotency-Key") String key) {}
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Sample())
        .setControllerAdvice(new DependencyErrors()).addFilters(new CorrelationFilter()).build();

    @Test void mapsBusinessErrorsToAgreedStatusCodes() throws Exception {
        mvc.perform(get("/rule")).andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.detail").value("Khóa học cần bài học"))
            .andExpect(jsonPath("$.correlationId").exists());
        mvc.perform(get("/forbidden")).andExpect(status().isForbidden());
        mvc.perform(get("/duplicate")).andExpect(status().isConflict());
        mvc.perform(get("/down")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/header")).andExpect(status().isBadRequest());
    }

    @Test void keepsValidCorrelationIdFromCaller() throws Exception {
        String id = "6f1c3b5e-2f0a-4c55-9a43-1c1f7d5e9b10";
        mvc.perform(get("/rule").header(CorrelationFilter.HEADER, id))
            .andExpect(header().string(CorrelationFilter.HEADER, id))
            .andExpect(jsonPath("$.correlationId").value(id));
    }
}
