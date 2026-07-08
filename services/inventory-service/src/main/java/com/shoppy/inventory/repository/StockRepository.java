package com.shoppy.inventory.repository;

import com.shoppy.inventory.model.StockItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface StockRepository extends JpaRepository<StockItem, UUID> {

    /**
     * Atomic check-and-decrement: the WHERE clause guards against overselling.
     * Returns 0 if there is not enough stock - no read-then-write race possible.
     */
    @Modifying
    @Query("UPDATE StockItem s SET s.available = s.available - :q, s.reserved = s.reserved + :q " +
           "WHERE s.productId = :pid AND s.available >= :q")
    int reserve(@Param("pid") UUID productId, @Param("q") int quantity);

    @Modifying
    @Query("UPDATE StockItem s SET s.available = s.available + :q, s.reserved = s.reserved - :q " +
           "WHERE s.productId = :pid")
    int release(@Param("pid") UUID productId, @Param("q") int quantity);
}
