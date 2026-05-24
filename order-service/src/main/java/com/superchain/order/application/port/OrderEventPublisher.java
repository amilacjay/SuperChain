package com.superchain.order.application.port;

import com.superchain.shared.events.DomainEvent;

public interface OrderEventPublisher {
    void publish(String topic, String key, DomainEvent event);
}
