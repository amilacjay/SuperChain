package com.superchain.inventory.infrastructure.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.superchain.inventory.application.InventoryService;
import com.superchain.shared.events.OrderCancelledEvent;
import com.superchain.shared.events.OrderCreatedEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderEventConsumer.class);

    private final InventoryService inventoryService;
    private final ObjectMapper     objectMapper;

    public OrderEventConsumer(InventoryService inventoryService, ObjectMapper objectMapper) {
        this.inventoryService = inventoryService;
        this.objectMapper     = objectMapper;
    }

    @KafkaListener(
        topics = "superchain.orders.created",
        groupId = "inventory-service-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onOrderCreated(ConsumerRecord<String, String> record) {
        try {
            var event = objectMapper.readValue(record.value(), OrderCreatedEvent.class);
            MDC.put("correlationId", event.correlationId());
            MDC.put("orderId", event.orderId());
            log.info("Received OrderCreatedEvent for orderId={}", event.orderId());

            for (var item : event.items()) {
                inventoryService.reserveStock(event.orderId(), item.skuCode(), item.quantity());
            }
        } catch (Exception e) {
            log.error("Error processing OrderCreatedEvent: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to process OrderCreatedEvent", e);
        } finally {
            MDC.clear();
        }
    }

    @KafkaListener(
        topics = "superchain.orders.cancelled",
        groupId = "inventory-service-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onOrderCancelled(ConsumerRecord<String, String> record) {
        try {
            var event = objectMapper.readValue(record.value(), OrderCancelledEvent.class);
            MDC.put("correlationId", event.correlationId());
            MDC.put("orderId", event.orderId());
            log.info("Received OrderCancelledEvent for orderId={}", event.orderId());

            inventoryService.releaseStock(event.orderId());
        } catch (Exception e) {
            log.error("Error processing OrderCancelledEvent: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to process OrderCancelledEvent", e);
        } finally {
            MDC.clear();
        }
    }
}
