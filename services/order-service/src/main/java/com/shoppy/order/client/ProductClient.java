package com.shoppy.order.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.UUID;

@Component
public class ProductClient {

    public record ProductView(UUID id, String name, BigDecimal price) {}

    private final RestClient client;

    public ProductClient(@Value("${shoppy.clients.product-url}") String baseUrl) {
        this.client = RestClient.create(baseUrl);
    }

    public ProductView getProduct(UUID id) {
        return client.get().uri("/api/products/{id}", id)
                .retrieve()
                .body(ProductView.class);
    }
}
