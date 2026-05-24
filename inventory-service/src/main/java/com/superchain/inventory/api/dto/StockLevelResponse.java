package com.superchain.inventory.api.dto;

public record StockLevelResponse(
        String skuCode,
        String productName,
        int availableQuantity,
        int reservedQuantity,
        int totalQuantity,
        boolean fromCache
) {}
