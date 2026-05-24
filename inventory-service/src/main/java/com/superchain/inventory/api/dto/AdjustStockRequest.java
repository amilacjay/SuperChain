package com.superchain.inventory.api.dto;

import jakarta.validation.constraints.NotNull;

public record AdjustStockRequest(
        @NotNull(message = "delta is required (positive to add, negative to subtract)")
        int delta
) {}
