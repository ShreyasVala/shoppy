package com.shoppy.order.events;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class Payloads {
    private Payloads() {}

    public record Item(UUID productId, int quantity, BigDecimal price) {}

    public record OrderCreated(UUID orderId, String userId, List<Item> items, BigDecimal totalAmount) {}
    public record OrderConfirmed(UUID orderId, String userId, BigDecimal totalAmount) {}
    public record OrderCancelled(UUID orderId, String userId, String reason) {}

    public record InventoryRejected(UUID orderId, String reason) {}
    public record PaymentCompleted(UUID orderId, UUID paymentId, BigDecimal amount) {}
    public record PaymentFailed(UUID orderId, String reason) {}
}
