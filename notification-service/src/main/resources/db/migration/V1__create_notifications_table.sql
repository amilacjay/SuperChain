-- Notification Service Schema V1: notifications table
CREATE TABLE notifications (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    correlation_id  VARCHAR(100) NOT NULL,
    channel         VARCHAR(20)  NOT NULL,
    recipient       VARCHAR(255) NOT NULL,
    subject         VARCHAR(500),
    body            TEXT         NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'SENT',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_notifications_correlation_id ON notifications(correlation_id);
CREATE INDEX idx_notifications_created_at     ON notifications(created_at DESC);
