package com.superchain.notification.application.handler;

import com.superchain.notification.application.NotificationService;
import com.superchain.notification.domain.model.Notification;
import com.superchain.notification.domain.model.NotificationChannel;
import com.superchain.shared.events.OrderCancelledEvent;
import org.springframework.stereotype.Component;

@Component
public class OrderCancelledHandler {

    private final NotificationService notificationService;

    public OrderCancelledHandler(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    public void handle(OrderCancelledEvent event) {
        var email = new Notification(
                event.correlationId(),
                NotificationChannel.EMAIL,
                event.customerId() + "@superchain.example.com",
                "Order Cancelled — #" + event.orderId(),
                "Your order #%s has been cancelled. Reason: %s. We're sorry for any inconvenience."
                        .formatted(event.orderId(), event.reason())
        );
        notificationService.sendNotification(email);

        var sms = new Notification(
                event.correlationId(),
                NotificationChannel.SMS,
                "+1-555-0100",
                null,
                "SuperChain: Order #%s cancelled. Reason: %s".formatted(event.orderId(), event.reason())
        );
        notificationService.sendNotification(sms);
    }
}
