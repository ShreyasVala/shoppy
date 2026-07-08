package com.shoppy.order.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

/**
 * Common envelope for every Shoppy event.
 * eventId       -> idempotency key for consumers
 * correlationId -> ties all events of one checkout saga together (= orderId)
 */
public record EventEnvelope(String eventId, String eventType, Instant occurredAt,
                            String correlationId, JsonNode payload) {

    public static EventEnvelope of(String eventType, String correlationId, Object payload, ObjectMapper om) {
        return new EventEnvelope(UUID.randomUUID().toString(), eventType, Instant.now(),
                correlationId, om.valueToTree(payload));
    }

    public <T> T payloadAs(Class<T> type, ObjectMapper om) throws JsonProcessingException {
        return om.treeToValue(payload, type);
    }
}
