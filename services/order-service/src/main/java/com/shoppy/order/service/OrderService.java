package com.shoppy.order.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoppy.order.client.CartClient;
import com.shoppy.order.client.ProductClient;
import com.shoppy.order.dto.OrderResponse;
import com.shoppy.order.events.EventEnvelope;
import com.shoppy.order.events.Payloads;
import com.shoppy.order.model.Order;
import com.shoppy.order.model.OrderItem;
import com.shoppy.order.model.OutboxEvent;
import com.shoppy.order.repository.OrderRepository;
import com.shoppy.order.repository.OutboxRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderService {

    private final OrderRepository orders;
    private final OutboxRepository outbox;
    private final CartClient cartClient;
    private final ProductClient productClient;
    private final ObjectMapper om;

    public OrderService(OrderRepository orders, OutboxRepository outbox,
                        CartClient cartClient, ProductClient productClient, ObjectMapper om) {
        this.orders = orders;
        this.outbox = outbox;
        this.cartClient = cartClient;
        this.productClient = productClient;
        this.om = om;
    }

    /**
     * Creates the order and its 'order.created' outbox row in ONE database
     * transaction (the transactional outbox pattern). No Kafka call happens
     * here - the OutboxRelay publishes asynchronously.
     */
    @Transactional
    public OrderResponse createOrder(Jwt jwt) throws JsonProcessingException {
        String userId = jwt.getSubject();
        String token = jwt.getTokenValue();

        Map<String, Integer> cart = cartClient.getCart(token);
        if (cart.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart is empty");
        }

        List<OrderItem> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<String, Integer> entry : cart.entrySet()) {
            UUID productId = UUID.fromString(entry.getKey());
            int quantity = entry.getValue();
            BigDecimal price = productClient.getProduct(productId).price();
            items.add(new OrderItem(productId, quantity, price));
            total = total.add(price.multiply(BigDecimal.valueOf(quantity)));
        }

        Order order = new Order();
        order.setUserId(userId);
        order.setItems(items);
        order.setTotalAmount(total);
        orders.save(order);

        List<Payloads.Item> eventItems = items.stream()
                .map(i -> new Payloads.Item(i.getProductId(), i.getQuantity(), i.getPrice()))
                .toList();
        EventEnvelope env = EventEnvelope.of("order.created", order.getId().toString(),
                new Payloads.OrderCreated(order.getId(), userId, eventItems, total), om);
        outbox.save(OutboxEvent.of("order.events", order.getId().toString(),
                "order.created", om.writeValueAsString(env)));

        cartClient.clear(token);
        return OrderResponse.from(order);
    }

    public List<OrderResponse> listOrders(String userId) {
        return orders.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderResponse::from).toList();
    }

    public OrderResponse getOrder(String userId, UUID id) {
        Order order = orders.findById(id)
                .filter(o -> o.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        return OrderResponse.from(order);
    }
}
