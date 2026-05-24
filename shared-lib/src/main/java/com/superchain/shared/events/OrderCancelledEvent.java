package com.superchain.shared.events;

import java.time.Instant;

public record OrderCancelledEvent(
        String eventId,
        String correlationId,
        Instant occurredAt,
        String orderId,
        String customerId,
        String reason
) implements DomainEvent {}
