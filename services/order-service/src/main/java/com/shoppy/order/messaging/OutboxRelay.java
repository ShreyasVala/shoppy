package com.shoppy.order.messaging;

import com.shoppy.order.model.OutboxEvent;
import com.shoppy.order.repository.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Polls unpublished outbox rows and publishes them to Kafka.
 * Marks rows published only AFTER the broker acknowledges -> at-least-once
 * delivery (consumers deduplicate via their idempotency ledger).
 * Production alternative: Debezium change-data-capture on the outbox table.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;

    public OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka) {
        this.outbox = outbox;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = outbox.findTop50ByPublishedFalseOrderByCreatedAtAsc();
        for (OutboxEvent e : batch) {
            try {
                kafka.send(e.getTopic(), e.getAggregateId(), e.getPayload()).get();
                e.setPublished(true);
                log.info("Published {} for aggregate {}", e.getEventType(), e.getAggregateId());
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                log.error("Failed to publish outbox event {} - will retry", e.getId(), ex);
                return; // stop the batch; unpublished rows retry on next tick
            }
        }
    }
}
