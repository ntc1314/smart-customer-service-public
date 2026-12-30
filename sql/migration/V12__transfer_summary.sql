-- V12: add transfer_summary to chat_session.
-- Stores a short AI-generated handoff summary (customer intent + what AI tried + why human is needed)
-- so the agent sees context at a glance instead of scrolling the full AI transcript.
-- Safe to run repeatedly on an existing db_chat database.

USE db_chat;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_session'
      AND COLUMN_NAME = 'transfer_summary'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_session ADD COLUMN transfer_summary VARCHAR(1000) NULL COMMENT ''AI转人工时生成的转接摘要，供客服快速了解上下文'' AFTER rejected_staff_ids',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
