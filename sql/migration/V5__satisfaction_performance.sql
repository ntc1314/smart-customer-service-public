-- UC-03 customer satisfaction feedback for chat sessions
USE db_chat;

CREATE TABLE IF NOT EXISTS `chat_session_feedback` (
    `id` BIGINT NOT NULL COMMENT 'feedback ID',
    `session_id` VARCHAR(64) NOT NULL COMMENT 'chat session identifier',
    `customer_id` BIGINT NOT NULL COMMENT 'customer identifier',
    `satisfaction` TINYINT NOT NULL COMMENT 'rating from 1 to 5',
    `comment` VARCHAR(500) DEFAULT NULL COMMENT 'customer comment',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT 'creation time',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_chat_session_feedback_session` (`session_id`),
    KEY `idx_chat_session_feedback_customer` (`customer_id`),
    CONSTRAINT `chk_chat_session_feedback_satisfaction` CHECK (`satisfaction` BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='chat session satisfaction feedback';
