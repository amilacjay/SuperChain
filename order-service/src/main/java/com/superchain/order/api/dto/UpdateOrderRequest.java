package com.superchain.order.api.dto;

import com.superchain.order.domain.model.OrderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateOrderRequest(
        @NotNull(message = "status is required")
        OrderStatus status
) {}
