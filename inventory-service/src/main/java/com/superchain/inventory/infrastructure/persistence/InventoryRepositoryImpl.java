package com.superchain.inventory.infrastructure.persistence;

import com.superchain.inventory.application.port.InventoryRepository;
import com.superchain.inventory.domain.model.InventoryItem;
import com.superchain.inventory.domain.model.ReservationStatus;
import com.superchain.inventory.domain.model.StockReservation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class InventoryRepositoryImpl implements InventoryRepository {

    private final JpaInventoryItemRepository    itemRepo;
    private final JpaStockReservationRepository reservationRepo;

    public InventoryRepositoryImpl(JpaInventoryItemRepository itemRepo,
                                   JpaStockReservationRepository reservationRepo) {
        this.itemRepo        = itemRepo;
        this.reservationRepo = reservationRepo;
    }

    @Override public InventoryItem save(InventoryItem item) { return itemRepo.save(item); }
    @Override public Optional<InventoryItem> findBySkuCode(String skuCode) { return itemRepo.findBySkuCode(skuCode); }
    @Override public Page<InventoryItem> findAll(Pageable pageable) { return itemRepo.findAll(pageable); }

    @Override public StockReservation saveReservation(StockReservation r) { return reservationRepo.save(r); }

    @Override
    public Optional<StockReservation> findActiveReservation(String orderId, String skuCode) {
        return reservationRepo.findActiveByOrderIdAndSkuCode(orderId, skuCode);
    }

    @Override
    public List<StockReservation> findReservationsByOrderId(String orderId, ReservationStatus status) {
        return reservationRepo.findByOrderIdAndStatus(orderId, status);
    }

    @Override
    public List<StockReservation> findReservationsBySkuCode(String skuCode, ReservationStatus status) {
        return reservationRepo.findBySkuCodeAndStatus(skuCode, status);
    }
}
