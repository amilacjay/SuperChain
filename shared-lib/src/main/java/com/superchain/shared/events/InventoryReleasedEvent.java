package com.superchain.shared.events;

import java.time.Instant;

public record InventoryReleasedEvent(
        String eventId,
        String correlationId,
        Instant occurredAt,
        String orderId,
        String skuCode,
        int releasedQuantity
) implements DomainEvent {}
