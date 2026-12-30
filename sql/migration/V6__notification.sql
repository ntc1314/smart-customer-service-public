USE db_workorder;
-- In-app notifications
CREATE TABLE IF NOT EXISTS sys_notification (
    id BIGINT NOT NULL PRIMARY KEY,
    recipient_id BIGINT NOT NULL,
    type VARCHAR(32) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    business_id BIGINT NULL,
    is_read TINYINT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notification_recipient_read (recipient_id, is_read),
    INDEX idx_notification_create_time (create_time)
);
