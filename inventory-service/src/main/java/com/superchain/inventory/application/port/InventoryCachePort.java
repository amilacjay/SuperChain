package com.superchain.inventory.application.port;

import java.util.Optional;

public interface InventoryCachePort {
    Optional<Integer> getAvailableStock(String skuCode);
    void putAvailableStock(String skuCode, int quantity);
    void evict(String skuCode);
}
