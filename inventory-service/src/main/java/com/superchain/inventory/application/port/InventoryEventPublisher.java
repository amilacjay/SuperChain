package com.superchain.inventory.application.port;

import com.superchain.shared.events.DomainEvent;

public interface InventoryEventPublisher {
    void publish(String topic, String key, DomainEvent event);
}
