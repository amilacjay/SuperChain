package com.superchain.notification.application.handler;

import com.superchain.notification.application.NotificationService;
import com.superchain.notification.domain.model.Notification;
import com.superchain.notification.domain.model.NotificationChannel;
import com.superchain.shared.events.OrderCreatedEvent;
import org.springframework.stereotype.Component;

@Component
public class OrderCreatedHandler {

    private final NotificationService notificationService;

    public OrderCreatedHandler(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    public void handle(OrderCreatedEvent event) {
        var notification = new Notification(
                event.correlationId(),
                NotificationChannel.EMAIL,
                event.customerId() + "@superchain.example.com",
                "Order Confirmation — #" + event.orderId(),
                "Your order #%s has been received. Total: %s. Thank you for shopping with SuperChain!"
                        .formatted(event.orderId(), event.totalAmount())
        );
        notificationService.sendNotification(notification);
    }
}
