package com.shoppy.inventory.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoppy.inventory.events.EventEnvelope;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class EventPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper om;

    public EventPublisher(KafkaTemplate<String, String> kafka, ObjectMapper om) {
        this.kafka = kafka;
        this.om = om;
    }

    public void publish(String topic, String key, EventEnvelope envelope) {
        try {
            kafka.send(topic, key, om.writeValueAsString(envelope)).get();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to publish " + envelope.eventType(), e);
        }
    }
}
