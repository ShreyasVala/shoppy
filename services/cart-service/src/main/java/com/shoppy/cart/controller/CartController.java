package com.shoppy.cart.controller;

import com.shoppy.cart.dto.CartDtos.AddItemRequest;
import com.shoppy.cart.dto.CartDtos.UpdateItemRequest;
import com.shoppy.cart.service.CartService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cart;

    public CartController(CartService cart) { this.cart = cart; }

    @GetMapping
    public Map<String, Integer> getCart(@AuthenticationPrincipal Jwt jwt) {
        return cart.getCart(jwt.getSubject());
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public void addItem(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AddItemRequest req) {
        cart.addItem(jwt.getSubject(), req.productId().toString(), req.quantity());
    }

    @PutMapping("/items/{productId}")
    public void updateItem(@AuthenticationPrincipal Jwt jwt, @PathVariable String productId,
                           @Valid @RequestBody UpdateItemRequest req) {
        cart.setItem(jwt.getSubject(), productId, req.quantity());
    }

    @DeleteMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@AuthenticationPrincipal Jwt jwt, @PathVariable String productId) {
        cart.removeItem(jwt.getSubject(), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@AuthenticationPrincipal Jwt jwt) { cart.clear(jwt.getSubject()); }
}
