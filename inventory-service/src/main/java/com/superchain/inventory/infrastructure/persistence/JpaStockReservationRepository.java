package com.superchain.inventory.infrastructure.persistence;

import com.superchain.inventory.domain.model.ReservationStatus;
import com.superchain.inventory.domain.model.StockReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaStockReservationRepository extends JpaRepository<StockReservation, UUID> {

    @Query("SELECT r FROM StockReservation r WHERE r.orderId = :orderId AND r.skuCode = :skuCode AND r.status = 'ACTIVE'")
    Optional<StockReservation> findActiveByOrderIdAndSkuCode(String orderId, String skuCode);

    List<StockReservation> findByOrderIdAndStatus(String orderId, ReservationStatus status);

    List<StockReservation> findBySkuCodeAndStatus(String skuCode, ReservationStatus status);
}
