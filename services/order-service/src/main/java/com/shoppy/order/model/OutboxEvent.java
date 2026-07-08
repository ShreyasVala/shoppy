package com.shoppy.order.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * Transactional outbox: event rows are written in the SAME database
 * transaction as the state change they describe. A scheduled relay
 * publishes unpublished rows to Kafka. This removes the dual-write problem.
 */
@Entity
@Table(name = "outbox")
@Getter @Setter @NoArgsConstructor
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String topic;

    /** Kafka message key (= orderId) so events for one order stay ordered. */
    @Column(nullable = false)
    private String aggregateId;

    @Column(nullable = false)
    private String eventType;

    @Column(nullable = false, columnDefinition = "text")
    private String payload;

    @CreationTimestamp
    @Column(name = "created_at")
    private Instant createdAt;

    @Column(nullable = false)
    private boolean published = false;

    public static OutboxEvent of(String topic, String aggregateId, String eventType, String payload) {
        OutboxEvent e = new OutboxEvent();
        e.topic = topic;
        e.aggregateId = aggregateId;
        e.eventType = eventType;
        e.payload = payload;
        return e;
    }
}
