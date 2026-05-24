package com.superchain.inventory.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateInventoryRequest(
        @NotBlank(message = "skuCode is required")
        String skuCode,

        @NotBlank(message = "productName is required")
        String productName,

        @NotNull @Min(0)
        int initialQuantity
) {}
