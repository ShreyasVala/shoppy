package com.shoppy.order.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoppy.order.events.EventEnvelope;
import com.shoppy.order.events.Payloads;
import com.shoppy.order.model.Order;
import com.shoppy.order.model.OutboxEvent;
import com.shoppy.order.model.ProcessedEvent;
import com.shoppy.order.repository.OrderRepository;
import com.shoppy.order.repository.OutboxRepository;
import com.shoppy.order.repository.ProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Closes the checkout saga:
 *   inventory.rejected -> CANCELLED (OUT_OF_STOCK)
 *   payment.completed  -> CONFIRMED
 *   payment.failed     -> CANCELLED (PAYMENT_FAILED)
 * Each outcome emits its own event via the outbox.
 */
@Component
public class SagaListener {

    private static final Logger log = LoggerFactory.getLogger(SagaListener.class);

    private final OrderRepository orders;
    private final OutboxRepository outbox;
    private final ProcessedEventRepository processed;
    private final ObjectMapper om;

    public SagaListener(OrderRepository orders, OutboxRepository outbox,
                        ProcessedEventRepository processed, ObjectMapper om) {
        this.orders = orders;
        this.outbox = outbox;
        this.processed = processed;
        this.om = om;
    }

    @KafkaListener(topics = {"inventory.events", "payment.events"}, groupId = "order-service")
    @Transactional
    public void handle(String message) throws Exception {
        EventEnvelope env = om.readValue(message, EventEnvelope.class);

        switch (env.eventType()) {
            case "inventory.rejected" -> {
                if (alreadyProcessed(env)) return;
                Payloads.InventoryRejected p = env.payloadAs(Payloads.InventoryRejected.class, om);
                cancel(p.orderId(), p.reason());
            }
            case "payment.completed" -> {
                if (alreadyProcessed(env)) return;
                Payloads.PaymentCompleted p = env.payloadAs(Payloads.PaymentCompleted.class, om);
                confirm(p.orderId());
            }
            case "payment.failed" -> {
                if (alreadyProcessed(env)) return;
                Payloads.PaymentFailed p = env.payloadAs(Payloads.PaymentFailed.class, om);
                cancel(p.orderId(), p.reason());
            }
            default -> { /* not for this service */ }
        }
    }

    /** Idempotency gate - Kafka delivery is at-least-once, duplicates are expected. */
    private boolean alreadyProcessed(EventEnvelope env) {
        if (processed.existsById(env.eventId())) {
            log.info("Skipping duplicate event {}", env.eventId());
            return true;
        }
        processed.save(new ProcessedEvent(env.eventId()));
        return false;
    }

    private void confirm(UUID orderId) throws Exception {
        Order order = orders.findById(orderId).orElse(null);
        if (order == null || order.isTerminal()) return;
        order.setStatus(Order.CONFIRMED);
        emit("order.confirmed", new Payloads.OrderConfirmed(orderId, order.getUserId(), order.getTotalAmount()), orderId);
        log.info("Order {} CONFIRMED", orderId);
    }

    private void cancel(UUID orderId, String reason) throws Exception {
        Order order = orders.findById(orderId).orElse(null);
        if (order == null || order.isTerminal()) return;
        order.setStatus(Order.CANCELLED);
        order.setCancelReason(reason);
        emit("order.cancelled", new Payloads.OrderCancelled(orderId, order.getUserId(), reason), orderId);
        log.info("Order {} CANCELLED ({})", orderId, reason);
    }

    private void emit(String eventType, Object payload, UUID orderId) throws Exception {
        EventEnvelope env = EventEnvelope.of(eventType, orderId.toString(), payload, om);
        outbox.save(OutboxEvent.of("order.events", orderId.toString(), eventType, om.writeValueAsString(env)));
    }
}
