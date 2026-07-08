package com.shoppy.order.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class CartClient {

    private final RestClient client;

    public CartClient(@Value("${shoppy.clients.cart-url}") String baseUrl) {
        this.client = RestClient.create(baseUrl);
    }

    public Map<String, Integer> getCart(String bearerToken) {
        return client.get().uri("/api/cart")
                .header("Authorization", "Bearer " + bearerToken)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Integer>>() {});
    }

    public void clear(String bearerToken) {
        client.delete().uri("/api/cart")
                .header("Authorization", "Bearer " + bearerToken)
                .retrieve()
                .toBodilessEntity();
    }
}
