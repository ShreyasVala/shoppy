package com.shoppy.inventory.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoppy.inventory.events.EventEnvelope;
import com.shoppy.inventory.events.Payloads;
import com.shoppy.inventory.model.ProcessedEvent;
import com.shoppy.inventory.repository.ProcessedEventRepository;
import com.shoppy.inventory.service.StockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PaymentEventsListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventsListener.class);

    private final ProcessedEventRepository processed;
    private final StockService stockService;
    private final EventPublisher publisher;
    private final ObjectMapper om;

    public PaymentEventsListener(ProcessedEventRepository processed, StockService stockService,
                                 EventPublisher publisher, ObjectMapper om) {
        this.processed = processed;
        this.stockService = stockService;
        this.publisher = publisher;
        this.om = om;
    }

    @KafkaListener(topics = "payment.events", groupId = "inventory-service")
    @Transactional
    public void onPaymentEvent(String message) throws Exception {
        EventEnvelope env = om.readValue(message, EventEnvelope.class);

        switch (env.eventType()) {
            case "payment.failed" -> {
                if (skipDuplicate(env)) return;
                Payloads.PaymentFailed p = env.payloadAs(Payloads.PaymentFailed.class, om);
                if (stockService.releaseByOrderId(p.orderId())) {
                    log.info("COMPENSATION: released stock for order {}", p.orderId());
                    publisher.publish("inventory.events", p.orderId().toString(),
                            EventEnvelope.of("stock.released", env.correlationId(),
                                    new Payloads.StockReleased(p.orderId()), om));
                }
            }
            case "payment.completed" -> {
                if (skipDuplicate(env)) return;
                Payloads.PaymentCompleted p = env.payloadAs(Payloads.PaymentCompleted.class, om);
                stockService.commitByOrderId(p.orderId());
            }
            default -> { }
        }
    }

    private boolean skipDuplicate(EventEnvelope env) {
        if (processed.existsById(env.eventId())) {
            log.info("Skipping duplicate event {}", env.eventId());
            return true;
        }
        processed.save(new ProcessedEvent(env.eventId()));
        return false;
    }
}
