package vn.utc.learning;

import java.util.Set;

/** Business reaction to events; runs inside the consumer transaction. */
public interface EventHandler {
    Set<String> types();
    void handle(EventEnvelope event);

    /**
     * The event that asks for the step behind {@code failed} to be undone, or null when nothing has to be undone.
     * Sent once every attempt to handle {@code failed} has failed.
     */
    default EventEnvelope compensation(EventEnvelope failed) { return null; }
}
