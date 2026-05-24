package com.superchain.notification.infrastructure.channel;

import com.superchain.notification.domain.model.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class EmailNotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationChannel.class);

    public void send(Notification notification) {
        log.info("[EMAIL] To: {} | Subject: {} | Body: {}",
                notification.getRecipient(),
                notification.getSubject(),
                notification.getBody());
    }
}
