package com.shoppy.order.dto;

import com.shoppy.order.model.Order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(UUID id, String status, String cancelReason,
                            BigDecimal totalAmount, List<ItemView> items, Instant createdAt) {

    public record ItemView(UUID productId, int quantity, BigDecimal price) {}

    public static OrderResponse from(Order o) {
        List<ItemView> items = o.getItems().stream()
                .map(i -> new ItemView(i.getProductId(), i.getQuantity(), i.getPrice()))
                .toList();
        return new OrderResponse(o.getId(), o.getStatus(), o.getCancelReason(),
                o.getTotalAmount(), items, o.getCreatedAt());
    }
}
