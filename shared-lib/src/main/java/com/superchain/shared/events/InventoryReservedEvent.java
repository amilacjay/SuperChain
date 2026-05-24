package com.superchain.shared.events;

import java.time.Instant;

public record InventoryReservedEvent(
        String eventId,
        String correlationId,
        Instant occurredAt,
        String orderId,
        String skuCode,
        int reservedQuantity
) implements DomainEvent {}
