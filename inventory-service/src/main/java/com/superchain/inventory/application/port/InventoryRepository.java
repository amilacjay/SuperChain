package com.superchain.inventory.application.port;

import com.superchain.inventory.domain.model.InventoryItem;
import com.superchain.inventory.domain.model.ReservationStatus;
import com.superchain.inventory.domain.model.StockReservation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface InventoryRepository {
    InventoryItem save(InventoryItem item);
    Optional<InventoryItem> findBySkuCode(String skuCode);
    Page<InventoryItem> findAll(Pageable pageable);

    StockReservation saveReservation(StockReservation reservation);
    Optional<StockReservation> findActiveReservation(String orderId, String skuCode);
    List<StockReservation> findReservationsByOrderId(String orderId, ReservationStatus status);
    List<StockReservation> findReservationsBySkuCode(String skuCode, ReservationStatus status);
}
