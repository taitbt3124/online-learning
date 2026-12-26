package vn.utc.learning;

import tools.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** Message format on exchange {@code learning.events} (design section 5). */
public record EventEnvelope(UUID eventId, String type, Instant occurredAt, String correlationId, JsonNode payload) {
    public UUID uuid(String field) {
        JsonNode value = payload.get(field);
        if (value == null || value.isNull()) throw new IllegalArgumentException("Missing field " + field + " in " + type);
        return UUID.fromString(value.asString());
    }
    public String text(String field) {
        JsonNode value = payload.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
    public long number(String field) {
        JsonNode value = payload.get(field);
        if (value == null || !value.canConvertToLong()) throw new IllegalArgumentException("Missing field " + field + " in " + type);
        return value.asLong();
    }
}
