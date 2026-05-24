package com.superchain.shared.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderCreatedEvent(
        String eventId,
        String correlationId,
        Instant occurredAt,
        String orderId,
        String customerId,
        List<OrderLineItem> items,
        BigDecimal totalAmount
) implements DomainEvent {}
