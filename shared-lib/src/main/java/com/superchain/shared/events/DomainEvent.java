package com.superchain.shared.events;

import java.time.Instant;

/**
 * Sealed interface for all domain events published to Kafka.
 * Exhaustive switch expressions over event types are guaranteed safe at compile time.
 */
public sealed interface DomainEvent
        permits OrderCreatedEvent,
                OrderUpdatedEvent,
                OrderCancelledEvent,
                InventoryReservedEvent,
                InventoryReleasedEvent {

    String eventId();
    String correlationId();
    Instant occurredAt();
}
