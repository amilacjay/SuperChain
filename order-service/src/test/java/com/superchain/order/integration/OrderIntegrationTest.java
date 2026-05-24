package com.superchain.order.integration;

import com.superchain.order.api.dto.CreateOrderRequest;
import com.superchain.order.api.dto.OrderResponse;
import com.superchain.order.api.dto.UpdateOrderRequest;
import com.superchain.order.domain.model.OrderStatus;
import com.superchain.shared.events.OrderCreatedEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class OrderIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    private KafkaConsumer<String, String> testConsumer;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @BeforeEach
    void setUpConsumer() {
        var props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "integration-test-consumer-" + System.currentTimeMillis());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        testConsumer = new KafkaConsumer<>(props);
        testConsumer.subscribe(List.of("superchain.orders.created", "superchain.orders.cancelled"));
    }

    @AfterEach
    void tearDownConsumer() {
        if (testConsumer != null) testConsumer.close();
    }

    @Test
    void createOrder_returns201_andPublishesOrderCreatedEvent() throws Exception {
        var request = new CreateOrderRequest("customer-001", List.of(
                new CreateOrderRequest.OrderItemRequest("SKU-WIDGET", 3, BigDecimal.valueOf(29.99))
        ));

        var response = restTemplate.postForEntity("/api/v1/orders", request, OrderResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getHeaders().getLocation()).isNotNull();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(OrderStatus.PENDING);

        var orderId = response.getBody().id().toString();

        // Poll Kafka for the OrderCreatedEvent
        var records = pollUntilFound("superchain.orders.created", orderId, 10);
        assertThat(records).isNotEmpty();
        var event = objectMapper.readValue(records.get(0).value(), OrderCreatedEvent.class);
        assertThat(event.orderId()).isEqualTo(orderId);
        assertThat(event.customerId()).isEqualTo("customer-001");
    }

    @Test
    void getOrder_afterCreate_returns200() {
        var request  = new CreateOrderRequest("customer-002", List.of(
                new CreateOrderRequest.OrderItemRequest("SKU-GADGET", 1, BigDecimal.valueOf(99.00))
        ));
        var created  = restTemplate.postForEntity("/api/v1/orders", request, OrderResponse.class);
        var location = created.getHeaders().getLocation();

        var fetched = restTemplate.getForEntity(location, OrderResponse.class);

        assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetched.getBody().customerId()).isEqualTo("customer-002");
        assertThat(fetched.getBody().status()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    void cancelOrder_returns204_andPublishesCancelledEvent() throws Exception {
        var request = new CreateOrderRequest("customer-003", List.of(
                new CreateOrderRequest.OrderItemRequest("SKU-THING", 1, BigDecimal.valueOf(19.99))
        ));
        var created = restTemplate.postForEntity("/api/v1/orders", request, OrderResponse.class);
        var orderId = created.getBody().id();

        var cancelResponse = restTemplate.exchange(
                "/api/v1/orders/" + orderId + "?reason=Test+cancel",
                HttpMethod.DELETE, null, Void.class);

        assertThat(cancelResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        var records = pollUntilFound("superchain.orders.cancelled", orderId.toString(), 10);
        assertThat(records).isNotEmpty();
    }

    @Test
    void updateOrder_invalidTransition_returns409() {
        var request = new CreateOrderRequest("customer-004", List.of(
                new CreateOrderRequest.OrderItemRequest("SKU-ABC", 1, BigDecimal.valueOf(10.00))
        ));
        var created = restTemplate.postForEntity("/api/v1/orders", request, OrderResponse.class);
        var orderId = created.getBody().id();

        // Try to go PENDING → DELIVERED directly (invalid)
        var updateRequest = new UpdateOrderRequest(OrderStatus.DELIVERED);
        var response = restTemplate.exchange(
                "/api/v1/orders/" + orderId,
                HttpMethod.PUT,
                new HttpEntity<>(updateRequest),
                Object.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    private List<ConsumerRecord<String, String>> pollUntilFound(String topic, String key, int maxSeconds) {
        var found = new ArrayList<ConsumerRecord<String, String>>();
        var deadline = System.currentTimeMillis() + (maxSeconds * 1000L);
        while (System.currentTimeMillis() < deadline && found.isEmpty()) {
            var records = testConsumer.poll(Duration.ofSeconds(1));
            for (var record : records) {
                if (topic.equals(record.topic()) && key.equals(record.key())) {
                    found.add(record);
                }
            }
        }
        return found;
    }
}
