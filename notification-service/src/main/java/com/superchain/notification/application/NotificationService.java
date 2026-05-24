package com.superchain.notification.application;

import com.superchain.notification.domain.model.Notification;
import com.superchain.notification.domain.model.NotificationChannel;
import com.superchain.notification.infrastructure.channel.EmailNotificationChannel;
import com.superchain.notification.infrastructure.channel.SmsNotificationChannel;
import com.superchain.notification.infrastructure.persistence.JpaNotificationRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class NotificationService {

    private final JpaNotificationRepository  notificationRepository;
    private final EmailNotificationChannel   emailChannel;
    private final SmsNotificationChannel     smsChannel;

    public NotificationService(JpaNotificationRepository notificationRepository,
                                EmailNotificationChannel emailChannel,
                                SmsNotificationChannel smsChannel) {
        this.notificationRepository = notificationRepository;
        this.emailChannel           = emailChannel;
        this.smsChannel             = smsChannel;
    }

    @Async
    @Transactional
    public void sendNotification(Notification notification) {
        // Persist audit record first
        notificationRepository.save(notification);

        // Route to appropriate channel
        switch (notification.getChannel()) {
            case EMAIL        -> emailChannel.send(notification);
            case SMS          -> smsChannel.send(notification);
            case INTERNAL_LOG -> {} // Already logged by caller
        }
    }

    @Transactional(readOnly = true)
    public List<Notification> getByCorrelationId(String correlationId) {
        return notificationRepository.findByCorrelationIdOrderByCreatedAtDesc(correlationId);
    }

    @Transactional(readOnly = true)
    public Notification getById(java.util.UUID id) {
        return notificationRepository.findById(id)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Notification not found: " + id));
    }
}
