package com.superchain.order.application;

import com.superchain.order.api.dto.CreateOrderRequest;
import com.superchain.order.api.mapper.OrderMapper;
import com.superchain.order.application.port.OrderEventPublisher;
import com.superchain.order.application.port.OrderRepository;
import com.superchain.order.domain.model.Order;
import com.superchain.order.domain.model.OrderStatus;
import com.superchain.shared.events.OrderCancelledEvent;
import com.superchain.shared.events.OrderCreatedEvent;
import com.superchain.shared.events.OrderUpdatedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock OrderRepository    orderRepository;
    @Mock OrderEventPublisher eventPublisher;
    @Mock OrderMapper         orderMapper;

    @InjectMocks OrderService orderService;

    @Test
    void createOrder_savesOrderAndPublishesOrderCreatedEvent() {
        var request = new CreateOrderRequest("customer-1", List.of(
                new CreateOrderRequest.OrderItemRequest("SKU-001", 2, BigDecimal.valueOf(49.99))
        ));
        var savedOrder = new Order("customer-1", List.of());
        when(orderRepository.save(any(Order.class))).thenReturn(savedOrder);
        when(orderMapper.toResponse(any())).thenReturn(null);

        orderService.createOrder(request);

        verify(orderRepository).save(any(Order.class));
        var topicCaptor = ArgumentCaptor.forClass(String.class);
        var eventCaptor = ArgumentCaptor.forClass(com.superchain.shared.events.DomainEvent.class);
        verify(eventPublisher).publish(topicCaptor.capture(), any(), eventCaptor.capture());
        assertThat(topicCaptor.getValue()).isEqualTo(OrderService.TOPIC_CREATED);
        assertThat(eventCaptor.getValue()).isInstanceOf(OrderCreatedEvent.class);
    }

    @Test
    void cancelOrder_whenPending_publishesOrderCancelledEvent() {
        var orderId = UUID.randomUUID();
        var order   = createSavedOrder(orderId, "customer-1", OrderStatus.PENDING);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenReturn(order);
        when(orderMapper.toResponse(any())).thenReturn(null);

        orderService.cancelOrder(orderId, "Changed my mind");

        var eventCaptor = ArgumentCaptor.forClass(com.superchain.shared.events.DomainEvent.class);
        verify(eventPublisher).publish(eq(OrderService.TOPIC_CANCELLED), any(), eventCaptor.capture());
        assertThat(eventCaptor.getValue()).isInstanceOf(OrderCancelledEvent.class);
        assertThat(((OrderCancelledEvent) eventCaptor.getValue()).reason()).isEqualTo("Changed my mind");
    }

    @Test
    void cancelOrder_whenDelivered_throwsIllegalStateException() {
        var orderId = UUID.randomUUID();
        var order   = createSavedOrder(orderId, "customer-1", OrderStatus.DELIVERED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(orderId, "reason"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DELIVERED");
    }

    @Test
    void updateOrderStatus_validTransition_publishesOrderUpdatedEvent() {
        var orderId = UUID.randomUUID();
        var order   = createSavedOrder(orderId, "customer-1", OrderStatus.PENDING);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenReturn(order);
        when(orderMapper.toResponse(any())).thenReturn(null);

        orderService.updateOrderStatus(orderId, OrderStatus.CONFIRMED);

        var eventCaptor = ArgumentCaptor.forClass(com.superchain.shared.events.DomainEvent.class);
        verify(eventPublisher).publish(eq(OrderService.TOPIC_UPDATED), any(), eventCaptor.capture());
        assertThat(eventCaptor.getValue()).isInstanceOf(OrderUpdatedEvent.class);
    }

    @Test
    void updateOrderStatus_invalidTransition_throwsIllegalStateException() {
        var orderId = UUID.randomUUID();
        var order   = createSavedOrder(orderId, "customer-1", OrderStatus.DELIVERED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateOrderStatus(orderId, OrderStatus.PENDING))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void getOrder_whenNotFound_throwsResponseStatusException() {
        var orderId = UUID.randomUUID();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrder(orderId))
                .isInstanceOf(ResponseStatusException.class);
    }

    // Helper: create an Order with the given status using reflection to bypass constructor limits
    private Order createSavedOrder(UUID id, String customerId, OrderStatus status) {
        var order = new Order(customerId, List.of());
        // Advance state to the desired status
        if (status != OrderStatus.PENDING) {
            order.transitionTo(OrderStatus.CONFIRMED);
        }
        if (status == OrderStatus.SHIPPED || status == OrderStatus.DELIVERED) {
            order.transitionTo(OrderStatus.SHIPPED);
        }
        if (status == OrderStatus.DELIVERED) {
            order.transitionTo(OrderStatus.DELIVERED);
        }
        if (status == OrderStatus.CANCELLED) {
            order.transitionTo(OrderStatus.CANCELLED);
        }
        return order;
    }
}
