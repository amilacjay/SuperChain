package com.superchain.order.application;

import com.superchain.order.api.dto.CreateOrderRequest;
import com.superchain.order.api.dto.OrderResponse;
import com.superchain.order.api.mapper.OrderMapper;
import com.superchain.order.application.port.OrderEventPublisher;
import com.superchain.order.application.port.OrderRepository;
import com.superchain.order.domain.model.Order;
import com.superchain.order.domain.model.OrderItem;
import com.superchain.order.domain.model.OrderStatus;
import com.superchain.shared.events.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class OrderService {

    static final String TOPIC_CREATED   = "superchain.orders.created";
    static final String TOPIC_UPDATED   = "superchain.orders.updated";
    static final String TOPIC_CANCELLED = "superchain.orders.cancelled";

    private final OrderRepository    orderRepository;
    private final OrderEventPublisher eventPublisher;
    private final OrderMapper         orderMapper;

    public OrderService(OrderRepository orderRepository,
                        OrderEventPublisher eventPublisher,
                        OrderMapper orderMapper) {
        this.orderRepository = orderRepository;
        this.eventPublisher  = eventPublisher;
        this.orderMapper     = orderMapper;
    }

    public OrderResponse createOrder(CreateOrderRequest request) {
        // Build domain object — items added via constructor which recalculates total
        var order = new Order(request.customerId(), List.of());
        List<OrderItem> items = request.items().stream()
                .map(i -> new OrderItem(order, i.skuCode(), i.quantity(), i.unitPrice()))
                .toList();
        items.forEach(order::addItem);

        var saved = orderRepository.save(order);

        var event = new OrderCreatedEvent(
                UUID.randomUUID().toString(),
                saved.getId().toString(),
                Instant.now(),
                saved.getId().toString(),
                saved.getCustomerId(),
                saved.getItems().stream()
                        .map(i -> new OrderLineItem(i.getSkuCode(), i.getQuantity(), i.getUnitPrice()))
                        .toList(),
                saved.getTotalAmount()
        );
        eventPublisher.publish(TOPIC_CREATED, saved.getId().toString(), event);

        return orderMapper.toResponse(saved);
    }

    public OrderResponse updateOrderStatus(UUID orderId, OrderStatus newStatus) {
        var order = findOrThrow(orderId);
        var previousStatus = order.getStatus().name();

        order.transitionTo(newStatus);
        var saved = orderRepository.save(order);

        var event = new OrderUpdatedEvent(
                UUID.randomUUID().toString(),
                saved.getId().toString(),
                Instant.now(),
                saved.getId().toString(),
                previousStatus,
                saved.getStatus().name()
        );
        eventPublisher.publish(TOPIC_UPDATED, saved.getId().toString(), event);

        return orderMapper.toResponse(saved);
    }

    public void cancelOrder(UUID orderId, String reason) {
        var order = findOrThrow(orderId);
        var customerId = order.getCustomerId();

        order.cancel();
        orderRepository.save(order);

        var event = new OrderCancelledEvent(
                UUID.randomUUID().toString(),
                orderId.toString(),
                Instant.now(),
                orderId.toString(),
                customerId,
                reason != null ? reason : "Cancelled by user"
        );
        eventPublisher.publish(TOPIC_CANCELLED, orderId.toString(), event);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(UUID orderId) {
        return orderMapper.toResponse(findOrThrow(orderId));
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> getAllOrders(Pageable pageable) {
        return orderRepository.findAll(pageable).map(orderMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getOrdersByCustomer(String customerId) {
        return orderRepository.findByCustomerId(customerId).stream()
                .map(orderMapper::toResponse)
                .toList();
    }

    private Order findOrThrow(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Order not found: " + orderId));
    }
}
