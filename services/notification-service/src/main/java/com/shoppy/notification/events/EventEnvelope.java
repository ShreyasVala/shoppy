package com.shoppy.notification.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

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
