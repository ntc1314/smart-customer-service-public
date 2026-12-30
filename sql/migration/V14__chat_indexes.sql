-- V14: add performance indexes to chat_session and chat_message.
-- Speeds up the queue dispatch query (WHERE status=? AND type=? ORDER BY queued_at, create_time)
-- and the history message query (WHERE session_id=? ORDER BY create_time).
-- Safe to run repeatedly on an existing db_chat database: each index is created only if absent.

USE db_chat;

-- idx_queue_dispatch on chat_session (type, status, queued_at, create_time)
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_session'
      AND INDEX_NAME = 'idx_queue_dispatch'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE chat_session ADD INDEX idx_queue_dispatch (type,status,queued_at,create_time)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- idx_last_message_time on chat_session (last_message_time)
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_session'
      AND INDEX_NAME = 'idx_last_message_time'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE chat_session ADD INDEX idx_last_message_time (last_message_time)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- idx_session_create on chat_message (session_id, create_time)
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_message'
      AND INDEX_NAME = 'idx_session_create'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE chat_message ADD INDEX idx_session_create (session_id, create_time)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
