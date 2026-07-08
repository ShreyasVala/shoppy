package com.shoppy.inventory.service;

import java.util.UUID;

public class OutOfStockException extends RuntimeException {
    public OutOfStockException(UUID productId) {
        super("Insufficient stock for product " + productId);
    }
}
