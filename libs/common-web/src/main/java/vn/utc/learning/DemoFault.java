package vn.utc.learning;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Controlled fault for the rollback demo: with DEMO_FAULT=readiness the service starts but never becomes ready. */
@Component
@ConditionalOnProperty(name = "DEMO_FAULT", havingValue = "readiness")
class DemoFault {
    private static final Logger LOG = LoggerFactory.getLogger(DemoFault.class);
    private final ApplicationContext context;

    DemoFault(ApplicationContext context) { this.context = context; }

    /** Spring Boot announces ACCEPTING_TRAFFIC last during startup, so the refusal has to answer that event. */
    @EventListener void refuse(AvailabilityChangeEvent<ReadinessState> event) {
        if (event.getState() != ReadinessState.ACCEPTING_TRAFFIC) return;
        LOG.error("DEMO_FAULT=readiness: this instance refuses traffic on purpose");
        AvailabilityChangeEvent.publish(context, ReadinessState.REFUSING_TRAFFIC);
    }
}
