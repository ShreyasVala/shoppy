package com.shoppy.notification.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoppy.notification.events.EventEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Demonstrates event fan-out: subscribes to the same order.events topic as
 * other services (its own consumer group = its own cursor over the log).
 * Mock email sender - logs instead of sending.
 */
@Component
public class OrderEventsListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventsListener.class);

    private final ObjectMapper om;

    public OrderEventsListener(ObjectMapper om) { this.om = om; }

    @KafkaListener(topics = "order.events", groupId = "notification-service")
    public void onOrderEvent(String message) throws Exception {
        EventEnvelope env = om.readValue(message, EventEnvelope.class);
        JsonNode p = env.payload();
        switch (env.eventType()) {
            case "order.confirmed" -> log.info("EMAIL to user {}: Your order {} is confirmed! Total: {}",
                    p.path("userId").asText(), p.path("orderId").asText(), p.path("totalAmount").asText());
            case "order.cancelled" -> log.info("EMAIL to user {}: Your order {} was cancelled. Reason: {}",
                    p.path("userId").asText(), p.path("orderId").asText(), p.path("reason").asText());
            default -> { }
        }
    }
}
