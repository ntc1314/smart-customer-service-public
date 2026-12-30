-- V8: add soft-recall fields to chat messages.
-- Safe to run repeatedly on an existing db_chat database.

USE db_chat;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_message'
      AND COLUMN_NAME = 'original_content'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_message ADD COLUMN original_content TEXT NULL COMMENT ''content before recall'' AFTER content',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_message'
      AND COLUMN_NAME = 'recalled'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_message ADD COLUMN recalled TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''whether the message was recalled'' AFTER original_content',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_message'
      AND COLUMN_NAME = 'recalled_at'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_message ADD COLUMN recalled_at DATETIME NULL COMMENT ''recall time'' AFTER recalled',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
