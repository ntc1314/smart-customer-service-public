-- V11: add queued_at to chat sessions for FIFO queue ordering and timeout judgment.
-- Safe to run repeatedly on an existing db_chat database.

USE db_chat;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_session'
      AND COLUMN_NAME = 'queued_at'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_session ADD COLUMN queued_at DATETIME NULL COMMENT ''time when session entered human waiting queue (FIFO ordering & timeout)'' AFTER last_message_time',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
