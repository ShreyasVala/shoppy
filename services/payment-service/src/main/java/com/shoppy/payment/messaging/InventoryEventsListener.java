package com.shoppy.payment.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoppy.payment.events.EventEnvelope;
import com.shoppy.payment.events.Payloads;
import com.shoppy.payment.model.Payment;
import com.shoppy.payment.model.ProcessedEvent;
import com.shoppy.payment.repository.PaymentRepository;
import com.shoppy.payment.repository.ProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Mock payment processor. Deterministic rule for demos:
 * totals ending in .99 are DECLINED (seeded 'Laptop Sticker' costs 0.99).
 */
@Component
public class InventoryEventsListener {

    private static final Logger log = LoggerFactory.getLogger(InventoryEventsListener.class);
    private static final BigDecimal FAIL_CENTS = new BigDecimal("0.99");

    private final ProcessedEventRepository processed;
    private final PaymentRepository payments;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper om;

    public InventoryEventsListener(ProcessedEventRepository processed, PaymentRepository payments,
                                   KafkaTemplate<String, String> kafka, ObjectMapper om) {
        this.processed = processed;
        this.payments = payments;
        this.kafka = kafka;
        this.om = om;
    }

    @KafkaListener(topics = "inventory.events", groupId = "payment-service")
    @Transactional
    public void onInventoryEvent(String message) throws Exception {
        EventEnvelope env = om.readValue(message, EventEnvelope.class);
        if (!"inventory.reserved".equals(env.eventType())) return;

        if (processed.existsById(env.eventId())) {
            log.info("Skipping duplicate event {}", env.eventId());
            return;
        }
        processed.save(new ProcessedEvent(env.eventId()));

        Payloads.InventoryReserved p = env.payloadAs(Payloads.InventoryReserved.class, om);
        boolean success = p.totalAmount().remainder(BigDecimal.ONE).compareTo(FAIL_CENTS) != 0;

        Payment payment = new Payment();
        payment.setOrderId(p.orderId());
        payment.setAmount(p.totalAmount());
        payment.setStatus(success ? "COMPLETED" : "FAILED");
        payments.save(payment);

        EventEnvelope out = success
                ? EventEnvelope.of("payment.completed", env.correlationId(),
                        new Payloads.PaymentCompleted(p.orderId(), payment.getId(), p.totalAmount()), om)
                : EventEnvelope.of("payment.failed", env.correlationId(),
                        new Payloads.PaymentFailed(p.orderId(), "CARD_DECLINED"), om);

        kafka.send("payment.events", p.orderId().toString(), om.writeValueAsString(out)).get();
        log.info("Payment {} for order {} ({})", payment.getStatus(), p.orderId(), p.totalAmount());
    }
}
