package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.autoconfigure.availability.ApplicationAvailabilityAutoConfiguration;

class DemoFaultTest {
    private static ReadinessState startWith(String fault) {
        try (var context = new SpringApplicationBuilder(ApplicationAvailabilityAutoConfiguration.class, DemoFault.class)
                .web(WebApplicationType.NONE).run("--DEMO_FAULT=" + fault)) {
            return context.getBean(ApplicationAvailability.class).getReadinessState();
        }
    }

    @Test void refusesTrafficOnlyWhenAskedTo() {
        assertEquals(ReadinessState.REFUSING_TRAFFIC, startWith("readiness"));
        assertEquals(ReadinessState.ACCEPTING_TRAFFIC, startWith(""));
    }
}
