package com.superchain.shared.events;

import java.time.Instant;

public record OrderUpdatedEvent(
        String eventId,
        String correlationId,
        Instant occurredAt,
        String orderId,
        String previousStatus,
        String newStatus
) implements DomainEvent {}
