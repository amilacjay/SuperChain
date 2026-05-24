package com.superchain.inventory.infrastructure.kafka;

import com.superchain.inventory.application.port.InventoryEventPublisher;
import com.superchain.shared.events.DomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

@Component
public class KafkaInventoryEventPublisher implements InventoryEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaInventoryEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaInventoryEventPublisher(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void publish(String topic, String key, DomainEvent event) {
        try {
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper()
                    .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
            var payload = mapper.writeValueAsString(event);

            var message = MessageBuilder
                    .withPayload(payload)
                    .setHeader(KafkaHeaders.TOPIC, topic)
                    .setHeader(KafkaHeaders.KEY, key)
                    .setHeader("X-Correlation-Id", event.correlationId())
                    .setHeader("X-Event-Type", event.getClass().getSimpleName())
                    .build();

            kafkaTemplate.send(message)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to publish {} to {}: {}", event.getClass().getSimpleName(), topic, ex.getMessage());
                        } else {
                            log.debug("Published {} to {}", event.getClass().getSimpleName(), topic);
                        }
                    });
        } catch (Exception e) {
            log.error("Serialization error publishing event: {}", e.getMessage(), e);
        }
    }
}
