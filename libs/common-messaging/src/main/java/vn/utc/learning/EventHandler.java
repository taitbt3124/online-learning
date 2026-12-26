package vn.utc.learning;

import java.util.Set;

/** Business reaction to events; runs inside the consumer transaction. */
public interface EventHandler {
    Set<String> types();
    void handle(EventEnvelope event);
}
