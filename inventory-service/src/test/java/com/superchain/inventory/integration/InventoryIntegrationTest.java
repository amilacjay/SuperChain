package com.superchain.inventory.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.superchain.inventory.api.dto.AdjustStockRequest;
import com.superchain.inventory.api.dto.CreateInventoryRequest;
import com.superchain.inventory.api.dto.ReservationResponse;
import com.superchain.inventory.api.dto.StockLevelResponse;
import com.superchain.shared.events.OrderCreatedEvent;
import com.superchain.shared.events.OrderLineItem;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class InventoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    private KafkaProducer<String, String> testProducer;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @BeforeEach
    void setUpProducer() {
        var props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        testProducer = new KafkaProducer<>(props);
    }

    @AfterEach
    void tearDown() {
        if (testProducer != null) testProducer.close();
    }

    @Test
    void createInventoryItem_returns201() {
        var request  = new CreateInventoryRequest("SKU-TEST-001", "Test Widget", 100);
        var response = restTemplate.postForEntity("/api/v1/inventory", request, Void.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void fullReserveFlow_viaKafka() throws Exception {
        // Seed inventory
        var skuCode = "SKU-KAFKA-TEST-" + UUID.randomUUID();
        restTemplate.postForEntity("/api/v1/inventory",
                new CreateInventoryRequest(skuCode, "Kafka Test Item", 50), Void.class);

        // Publish OrderCreatedEvent to Kafka
        var orderId = UUID.randomUUID().toString();
        var event   = new OrderCreatedEvent(
                UUID.randomUUID().toString(), orderId, Instant.now(), orderId, "cust-1",
                List.of(new OrderLineItem(skuCode, 3, BigDecimal.valueOf(10.00))),
                BigDecimal.valueOf(30.00));
        var payload = objectMapper.writeValueAsString(event);
        testProducer.send(new ProducerRecord<>("superchain.orders.created", orderId, payload)).get();

        // Wait for inventory-service consumer to process the event
        await().atMost(15, TimeUnit.SECONDS).untilAsserted(() -> {
            var stockResponse = restTemplate.getForEntity("/api/v1/inventory/" + skuCode, StockLevelResponse.class);
            assertThat(stockResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(stockResponse.getBody().availableQuantity()).isEqualTo(47); // 50 - 3
            assertThat(stockResponse.getBody().reservedQuantity()).isEqualTo(3);
        });

        // Verify reservation exists
        var reservations = restTemplate.getForEntity(
                "/api/v1/inventory/" + skuCode + "/reservations", ReservationResponse[].class);
        assertThat(reservations.getBody()).isNotNull();
        assertThat(reservations.getBody()).anyMatch(r -> orderId.equals(r.orderId()));
    }

    @Test
    void cacheAside_secondRequestServedFromRedis() {
        var skuCode = "SKU-CACHE-" + UUID.randomUUID();
        restTemplate.postForEntity("/api/v1/inventory",
                new CreateInventoryRequest(skuCode, "Cache Test", 20), Void.class);

        // First request — cache miss
        var first = restTemplate.getForEntity("/api/v1/inventory/" + skuCode, StockLevelResponse.class);
        assertThat(first.getBody().fromCache()).isFalse();

        // Second request — cache hit
        var second = restTemplate.getForEntity("/api/v1/inventory/" + skuCode, StockLevelResponse.class);
        assertThat(second.getBody().fromCache()).isTrue();
    }

    @Test
    void concurrentReservation_neverOversells() throws Exception {
        var skuCode   = "SKU-CONCURRENT-" + UUID.randomUUID();
        var totalStock = 10;
        restTemplate.postForEntity("/api/v1/inventory",
                new CreateInventoryRequest(skuCode, "Limited Item", totalStock), Void.class);

        // Publish 5 OrderCreatedEvents each reserving 3 units (only 3 should succeed: 10/3 = 3 with 1 leftover)
        var executor  = Executors.newFixedThreadPool(5);
        var futures   = new ArrayList<Future<?>>();
        var published = new AtomicInteger(0);

        for (int i = 0; i < 5; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                try {
                    var orderId = "concurrent-order-" + idx;
                    var evt     = new OrderCreatedEvent(
                            UUID.randomUUID().toString(), orderId, Instant.now(), orderId, "cust-x",
                            List.of(new OrderLineItem(skuCode, 3, BigDecimal.valueOf(5.00))),
                            BigDecimal.valueOf(15.00));
                    testProducer.send(new ProducerRecord<>(
                            "superchain.orders.created", orderId, objectMapper.writeValueAsString(evt))).get();
                    published.incrementAndGet();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                return null;
            }));
        }
        futures.forEach(f -> { try { f.get(); } catch (Exception ignore) {} });
        executor.shutdown();

        // Wait for processing to settle
        await().atMost(20, TimeUnit.SECONDS).untilAsserted(() -> {
            var stock = restTemplate.getForEntity("/api/v1/inventory/" + skuCode, StockLevelResponse.class);
            // Available must NEVER go below 0
            assertThat(stock.getBody().availableQuantity()).isGreaterThanOrEqualTo(0);
            // Total reserved must not exceed totalStock
            assertThat(stock.getBody().reservedQuantity()).isLessThanOrEqualTo(totalStock);
        });
    }

    @Test
    void adjustStock_updatesQuantityAndEvictsCache() {
        var skuCode = "SKU-ADJUST-" + UUID.randomUUID();
        restTemplate.postForEntity("/api/v1/inventory",
                new CreateInventoryRequest(skuCode, "Adjust Test", 10), Void.class);

        // Pre-populate cache
        restTemplate.getForEntity("/api/v1/inventory/" + skuCode, StockLevelResponse.class);

        // Adjust +5
        restTemplate.put("/api/v1/inventory/" + skuCode + "/adjust", new AdjustStockRequest(5));

        // After adjust, cache should be evicted — next read from DB
        var response = restTemplate.getForEntity("/api/v1/inventory/" + skuCode, StockLevelResponse.class);
        assertThat(response.getBody().totalQuantity()).isEqualTo(15);
        assertThat(response.getBody().fromCache()).isFalse(); // evicted, re-populated
    }
}
