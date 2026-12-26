package vn.utc.learning;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Controlled fault for the rollback demo: with DEMO_FAULT=readiness the service starts but never becomes ready. */
@Component
@ConditionalOnProperty(name = "DEMO_FAULT", havingValue = "readiness")
class DemoFault {
    private static final Logger LOG = LoggerFactory.getLogger(DemoFault.class);

    @EventListener void refuse(ApplicationReadyEvent event) {
        LOG.error("DEMO_FAULT=readiness: this instance refuses traffic on purpose");
        AvailabilityChangeEvent.publish(event.getApplicationContext(), ReadinessState.REFUSING_TRAFFIC);
    }
}
