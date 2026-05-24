package com.superchain.notification.application.handler;

import com.superchain.notification.application.NotificationService;
import com.superchain.notification.domain.model.Notification;
import com.superchain.notification.domain.model.NotificationChannel;
import com.superchain.shared.events.OrderUpdatedEvent;
import org.springframework.stereotype.Component;

@Component
public class OrderUpdatedHandler {

    private final NotificationService notificationService;

    public OrderUpdatedHandler(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    public void handle(OrderUpdatedEvent event) {
        var notification = new Notification(
                event.correlationId(),
                NotificationChannel.EMAIL,
                event.orderId() + "@superchain.example.com",
                "Order Status Update — #" + event.orderId(),
                "Your order #%s status has changed from %s to %s."
                        .formatted(event.orderId(), event.previousStatus(), event.newStatus())
        );
        notificationService.sendNotification(notification);
    }
}
