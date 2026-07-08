package com.shoppy.inventory.events;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class Payloads {
    private Payloads() {}

    public record Item(UUID productId, int quantity, BigDecimal price) {}

    public record OrderCreated(UUID orderId, String userId, List<Item> items, BigDecimal totalAmount) {}
    public record InventoryReserved(UUID orderId, BigDecimal totalAmount) {}
    public record InventoryRejected(UUID orderId, String reason) {}
    public record PaymentFailed(UUID orderId, String reason) {}
    public record PaymentCompleted(UUID orderId, UUID paymentId, BigDecimal amount) {}
    public record StockReleased(UUID orderId) {}
}
