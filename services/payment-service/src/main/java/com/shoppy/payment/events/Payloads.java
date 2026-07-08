package com.shoppy.payment.events;

import java.math.BigDecimal;
import java.util.UUID;

public final class Payloads {
    private Payloads() {}

    public record InventoryReserved(UUID orderId, BigDecimal totalAmount) {}
    public record PaymentCompleted(UUID orderId, UUID paymentId, BigDecimal amount) {}
    public record PaymentFailed(UUID orderId, String reason) {}
}
