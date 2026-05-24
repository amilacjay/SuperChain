package com.superchain.notification.infrastructure.channel;

import com.superchain.notification.domain.model.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class SmsNotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(SmsNotificationChannel.class);

    public void send(Notification notification) {
        log.info("[SMS] To: {} | Message: {}", notification.getRecipient(), notification.getBody());
    }
}
