package com.superchain.inventory.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "stock_reservations")
public class StockReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "order_id", nullable = false, length = 100)
    private String orderId;

    @Column(name = "sku_code", nullable = false, length = 100)
    private String skuCode;

    @Column(name = "reserved_quantity", nullable = false)
    private int reservedQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StockReservation() {}

    public StockReservation(String orderId, String skuCode, int reservedQuantity) {
        this.orderId = orderId;
        this.skuCode = skuCode;
        this.reservedQuantity = reservedQuantity;
        this.status = ReservationStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    public void release() {
        this.status = ReservationStatus.RELEASED;
    }

    public void consume() {
        this.status = ReservationStatus.CONSUMED;
    }

    public UUID getId() { return id; }
    public String getOrderId() { return orderId; }
    public String getSkuCode() { return skuCode; }
    public int getReservedQuantity() { return reservedQuantity; }
    public ReservationStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
