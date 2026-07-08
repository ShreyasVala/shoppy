package com.shoppy.inventory.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoppy.inventory.events.EventEnvelope;
import com.shoppy.inventory.events.Payloads;
import com.shoppy.inventory.model.ProcessedEvent;
import com.shoppy.inventory.repository.ProcessedEventRepository;
import com.shoppy.inventory.service.OutOfStockException;
import com.shoppy.inventory.service.StockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OrderEventsListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventsListener.class);

    private final ProcessedEventRepository processed;
    private final StockService stockService;
    private final EventPublisher publisher;
    private final ObjectMapper om;

    public OrderEventsListener(ProcessedEventRepository processed, StockService stockService,
                               EventPublisher publisher, ObjectMapper om) {
        this.processed = processed;
        this.stockService = stockService;
        this.publisher = publisher;
        this.om = om;
    }

    @KafkaListener(topics = "order.events", groupId = "inventory-service")
    @Transactional
    public void onOrderEvent(String message) throws Exception {
        EventEnvelope env = om.readValue(message, EventEnvelope.class);
        if (!"order.created".equals(env.eventType())) return;

        if (processed.existsById(env.eventId())) {
            log.info("Skipping duplicate event {}", env.eventId());
            return;
        }
        processed.save(new ProcessedEvent(env.eventId()));

        Payloads.OrderCreated p = env.payloadAs(Payloads.OrderCreated.class, om);
        try {
            stockService.reserveAll(p.orderId(), p.items());
            log.info("Stock RESERVED for order {}", p.orderId());
            publisher.publish("inventory.events", p.orderId().toString(),
                    EventEnvelope.of("inventory.reserved", env.correlationId(),
                            new Payloads.InventoryReserved(p.orderId(), p.totalAmount()), om));
        } catch (OutOfStockException e) {
            log.info("Stock REJECTED for order {}: {}", p.orderId(), e.getMessage());
            publisher.publish("inventory.events", p.orderId().toString(),
                    EventEnvelope.of("inventory.rejected", env.correlationId(),
                            new Payloads.InventoryRejected(p.orderId(), "OUT_OF_STOCK"), om));
        }
    }
}
