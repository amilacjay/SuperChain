package com.superchain.inventory.api.dto;

import com.superchain.inventory.domain.model.ReservationStatus;

import java.time.Instant;
import java.util.UUID;

public record ReservationResponse(
        UUID id,
        String orderId,
        String skuCode,
        int reservedQuantity,
        ReservationStatus status,
        Instant createdAt
) {}
