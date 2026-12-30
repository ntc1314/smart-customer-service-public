-- V9: add skill group and last-message-time to chat sessions.
-- Safe to run repeatedly on an existing db_chat database.

USE db_chat;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_session'
      AND COLUMN_NAME = 'skill_group'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_session ADD COLUMN skill_group VARCHAR(50) NULL COMMENT ''skill group for staff allocation'' AFTER channel',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_session'
      AND COLUMN_NAME = 'last_message_time'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_session ADD COLUMN last_message_time DATETIME NULL COMMENT ''time of the last customer message (active idle timeout)'' AFTER skill_group',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
