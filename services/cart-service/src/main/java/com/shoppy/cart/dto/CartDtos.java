package com.shoppy.cart.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public final class CartDtos {
    private CartDtos() {}

    public record AddItemRequest(@NotNull UUID productId, @Min(1) int quantity) {}

    public record UpdateItemRequest(@Min(1) int quantity) {}
}
