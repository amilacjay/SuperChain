package com.superchain.inventory.domain.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_items")
public class InventoryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "sku_code", unique = true, nullable = false, length = 100)
    private String skuCode;

    @Column(name = "product_name", nullable = false, length = 255)
    private String productName;

    @Column(name = "total_quantity", nullable = false)
    private int totalQuantity;

    @Column(name = "reserved_quantity", nullable = false)
    private int reservedQuantity;

    @Column(name = "available_quantity", nullable = false)
    private int availableQuantity;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryItem() {}

    public InventoryItem(String skuCode, String productName, int initialQuantity) {
        this.skuCode = skuCode;
        this.productName = productName;
        this.totalQuantity = initialQuantity;
        this.reservedQuantity = 0;
        this.availableQuantity = initialQuantity;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void reserve(int quantity) {
        if (quantity > availableQuantity) {
            throw new IllegalStateException(
                "Insufficient stock for SKU %s: requested=%d available=%d".formatted(skuCode, quantity, availableQuantity));
        }
        this.reservedQuantity += quantity;
        this.availableQuantity -= quantity;
        this.updatedAt = Instant.now();
    }

    public void release(int quantity) {
        this.reservedQuantity = Math.max(0, this.reservedQuantity - quantity);
        this.availableQuantity = this.totalQuantity - this.reservedQuantity;
        this.updatedAt = Instant.now();
    }

    public void adjustStock(int delta) {
        this.totalQuantity += delta;
        this.availableQuantity = this.totalQuantity - this.reservedQuantity;
        if (this.availableQuantity < 0) {
            throw new IllegalStateException("Stock adjustment would result in negative available quantity for SKU " + skuCode);
        }
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getSkuCode() { return skuCode; }
    public String getProductName() { return productName; }
    public int getTotalQuantity() { return totalQuantity; }
    public int getReservedQuantity() { return reservedQuantity; }
    public int getAvailableQuantity() { return availableQuantity; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
