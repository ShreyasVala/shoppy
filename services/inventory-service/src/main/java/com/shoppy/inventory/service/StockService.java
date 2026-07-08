package com.shoppy.inventory.service;

import com.shoppy.inventory.events.Payloads;
import com.shoppy.inventory.model.Reservation;
import com.shoppy.inventory.repository.ReservationRepository;
import com.shoppy.inventory.repository.StockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class StockService {

    private final StockRepository stock;
    private final ReservationRepository reservations;

    public StockService(StockRepository stock, ReservationRepository reservations) {
        this.stock = stock;
        this.reservations = reservations;
    }

    /**
     * Reserves every item or nothing: REQUIRES_NEW so that throwing
     * OutOfStockException rolls back partial reservations without
     * affecting the caller's transaction (the idempotency ledger).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reserveAll(UUID orderId, List<Payloads.Item> items) {
        Map<UUID, Integer> reservedItems = new HashMap<>();
        for (Payloads.Item item : items) {
            if (stock.reserve(item.productId(), item.quantity()) == 0) {
                throw new OutOfStockException(item.productId()); // rolls back this tx
            }
            reservedItems.merge(item.productId(), item.quantity(), Integer::sum);
        }
        Reservation r = new Reservation();
        r.setOrderId(orderId);
        r.setItems(reservedItems);
        reservations.save(r);
    }

    /** Compensating action: returns reserved stock when payment fails. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean releaseByOrderId(UUID orderId) {
        return reservations.findByOrderId(orderId)
                .filter(r -> Reservation.RESERVED.equals(r.getStatus()))
                .map(r -> {
                    r.getItems().forEach((pid, qty) -> stock.release(pid, qty));
                    r.setStatus(Reservation.RELEASED);
                    return true;
                }).orElse(false);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void commitByOrderId(UUID orderId) {
        reservations.findByOrderId(orderId)
                .filter(r -> Reservation.RESERVED.equals(r.getStatus()))
                .ifPresent(r -> r.setStatus(Reservation.COMMITTED));
    }
}
