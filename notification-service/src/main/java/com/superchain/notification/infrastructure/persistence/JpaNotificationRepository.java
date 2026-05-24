package com.superchain.notification.infrastructure.persistence;

import com.superchain.notification.domain.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface JpaNotificationRepository extends JpaRepository<Notification, UUID> {
    List<Notification> findByCorrelationIdOrderByCreatedAtDesc(String correlationId);
}
