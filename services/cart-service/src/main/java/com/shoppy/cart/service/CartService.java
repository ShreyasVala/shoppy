package com.shoppy.cart.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class CartService {

    private static final Duration CART_TTL = Duration.ofDays(7);

    private final StringRedisTemplate redis;

    public CartService(StringRedisTemplate redis) { this.redis = redis; }

    private String key(String userId) { return "cart:" + userId; }

    public void addItem(String userId, String productId, int quantity) {
        redis.opsForHash().increment(key(userId), productId, quantity);
        redis.expire(key(userId), CART_TTL); // refresh TTL on activity
    }

    public void setItem(String userId, String productId, int quantity) {
        redis.opsForHash().put(key(userId), productId, String.valueOf(quantity));
        redis.expire(key(userId), CART_TTL);
    }

    public Map<String, Integer> getCart(String userId) {
        Map<Object, Object> raw = redis.opsForHash().entries(key(userId));
        Map<String, Integer> cart = new LinkedHashMap<>();
        raw.forEach((k, v) -> cart.put(k.toString(), Integer.parseInt(v.toString())));
        return cart;
    }

    public void removeItem(String userId, String productId) {
        redis.opsForHash().delete(key(userId), productId);
    }

    public void clear(String userId) { redis.delete(key(userId)); }
}
