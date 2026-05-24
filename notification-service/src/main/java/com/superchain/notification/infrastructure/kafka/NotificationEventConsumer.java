package com.superchain.notification.infrastructure.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.superchain.notification.application.handler.*;
import com.superchain.shared.events.*;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class NotificationEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventConsumer.class);

    private final ObjectMapper             objectMapper;
    private final OrderCreatedHandler      orderCreatedHandler;
    private final OrderUpdatedHandler      orderUpdatedHandler;
    private final OrderCancelledHandler    orderCancelledHandler;
    private final InventoryReservedHandler inventoryReservedHandler;

    public NotificationEventConsumer(ObjectMapper objectMapper,
                                     OrderCreatedHandler orderCreatedHandler,
                                     OrderUpdatedHandler orderUpdatedHandler,
                                     OrderCancelledHandler orderCancelledHandler,
                                     InventoryReservedHandler inventoryReservedHandler) {
        this.objectMapper             = objectMapper;
        this.orderCreatedHandler      = orderCreatedHandler;
        this.orderUpdatedHandler      = orderUpdatedHandler;
        this.orderCancelledHandler    = orderCancelledHandler;
        this.inventoryReservedHandler = inventoryReservedHandler;
    }

    @KafkaListener(
        topics = "superchain.orders.created",
        groupId = "notification-service-group"
    )
    public void onOrderCreated(ConsumerRecord<String, String> record) {
        processEvent(record, "OrderCreatedEvent", payload -> {
            var event = objectMapper.readValue(payload, OrderCreatedEvent.class);
            MDC.put("correlationId", event.correlationId());
            orderCreatedHandler.handle(event);
        });
    }

    @KafkaListener(
        topics = "superchain.orders.updated",
        groupId = "notification-service-group"
    )
    public void onOrderUpdated(ConsumerRecord<String, String> record) {
        processEvent(record, "OrderUpdatedEvent", payload -> {
            var event = objectMapper.readValue(payload, OrderUpdatedEvent.class);
            MDC.put("correlationId", event.correlationId());
            orderUpdatedHandler.handle(event);
        });
    }

    @KafkaListener(
        topics = "superchain.orders.cancelled",
        groupId = "notification-service-group"
    )
    public void onOrderCancelled(ConsumerRecord<String, String> record) {
        processEvent(record, "OrderCancelledEvent", payload -> {
            var event = objectMapper.readValue(payload, OrderCancelledEvent.class);
            MDC.put("correlationId", event.correlationId());
            orderCancelledHandler.handle(event);
        });
    }

    @KafkaListener(
        topics = "superchain.inventory.reserved",
        groupId = "notification-service-group"
    )
    public void onInventoryReserved(ConsumerRecord<String, String> record) {
        processEvent(record, "InventoryReservedEvent", payload -> {
            var event = objectMapper.readValue(payload, InventoryReservedEvent.class);
            MDC.put("correlationId", event.correlationId());
            inventoryReservedHandler.handle(event);
        });
    }

    @KafkaListener(
        topics = "superchain.inventory.released",
        groupId = "notification-service-group"
    )
    public void onInventoryReleased(ConsumerRecord<String, String> record) {
        processEvent(record, "InventoryReleasedEvent", payload -> {
            var event = objectMapper.readValue(payload, InventoryReleasedEvent.class);
            MDC.put("correlationId", event.correlationId());
            log.info("[INVENTORY] Released {} units of SKU {} for order {}",
                    event.releasedQuantity(), event.skuCode(), event.orderId());
        });
    }

    private void processEvent(ConsumerRecord<String, String> record, String eventType, EventProcessor processor) {
        try {
            log.debug("Processing {} from partition {} offset {}", eventType, record.partition(), record.offset());
            processor.process(record.value());
        } catch (Exception e) {
            log.error("Error processing {}: {}", eventType, e.getMessage(), e);
            throw new RuntimeException("Failed to process " + eventType, e);
        } finally {
            MDC.clear();
        }
    }

    @FunctionalInterface
    private interface EventProcessor {
        void process(String payload) throws Exception;
    }
}
