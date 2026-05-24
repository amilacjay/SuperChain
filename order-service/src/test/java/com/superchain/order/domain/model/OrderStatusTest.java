package com.superchain.order.domain.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusTest {

    @ParameterizedTest(name = "{0} → {1} should be {2}")
    @CsvSource({
        // PENDING valid transitions
        "PENDING,   CONFIRMED, true",
        "PENDING,   CANCELLED, true",
        // PENDING invalid transitions
        "PENDING,   SHIPPED,   false",
        "PENDING,   DELIVERED, false",
        "PENDING,   PENDING,   false",
        // CONFIRMED valid transitions
        "CONFIRMED, SHIPPED,   true",
        "CONFIRMED, CANCELLED, true",
        // CONFIRMED invalid transitions
        "CONFIRMED, PENDING,   false",
        "CONFIRMED, DELIVERED, false",
        "CONFIRMED, CONFIRMED, false",
        // SHIPPED valid transitions
        "SHIPPED,   DELIVERED, true",
        // SHIPPED invalid transitions
        "SHIPPED,   PENDING,   false",
        "SHIPPED,   CONFIRMED, false",
        "SHIPPED,   CANCELLED, false",
        "SHIPPED,   SHIPPED,   false",
        // DELIVERED — terminal
        "DELIVERED, PENDING,   false",
        "DELIVERED, CONFIRMED, false",
        "DELIVERED, SHIPPED,   false",
        "DELIVERED, CANCELLED, false",
        // CANCELLED — terminal
        "CANCELLED, PENDING,   false",
        "CANCELLED, CONFIRMED, false"
    })
    void canTransitionTo(OrderStatus from, OrderStatus to, boolean expected) {
        assertThat(from.canTransitionTo(to)).isEqualTo(expected);
    }
}
