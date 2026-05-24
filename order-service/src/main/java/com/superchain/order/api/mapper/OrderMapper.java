package com.superchain.order.api.mapper;

import com.superchain.order.api.dto.CreateOrderRequest;
import com.superchain.order.api.dto.OrderResponse;
import com.superchain.order.domain.model.Order;
import com.superchain.order.domain.model.OrderItem;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderMapper {

    public List<OrderItem> toItems(Order order, List<CreateOrderRequest.OrderItemRequest> requests) {
        return requests.stream()
                .map(r -> new OrderItem(order, r.skuCode(), r.quantity(), r.unitPrice()))
                .toList();
    }

    public OrderResponse toResponse(Order order) {
        var items = order.getItems().stream()
                .map(i -> new OrderResponse.OrderItemResponse(i.getId(), i.getSkuCode(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderResponse(
                order.getId(),
                order.getCustomerId(),
                order.getStatus(),
                order.getTotalAmount(),
                items,
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }
}
