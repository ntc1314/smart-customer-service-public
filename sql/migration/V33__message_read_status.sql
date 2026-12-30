-- V33: 消息已读状态（已读回执 read receipt）
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V33__message_read_status.sql
-- 说明：initdb 仅在空卷跑一次，现有库需手动补跑本文件。
-- 本文件为幂等脚本：列/索引已存在时自动跳过，可重复执行（既用于新库 initdb，也用于存量库补跑）。

SET NAMES utf8mb4;

USE db_chat;

-- ① read_status：接收方是否已读（0-未读, 1-已读），用于发送方查看「已读」回执
--    read_time ：接收方首次阅读时间
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_message'
      AND COLUMN_NAME = 'read_status'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_message ADD COLUMN read_status TINYINT NOT NULL DEFAULT 0 COMMENT ''已读状态：0-未读, 1-已读''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_message'
      AND COLUMN_NAME = 'read_time'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE chat_message ADD COLUMN read_time DATETIME DEFAULT NULL COMMENT ''接收方阅读时间''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ② 历史 AI 消息无需「已读」回执（AI 默认视为已读），直接置为已读，
--    避免被当成未读消息、在打开会话时触发大量无意义回执广播。
UPDATE chat_message SET read_status = 1 WHERE sender_type = 'ai' AND read_status = 0;

-- ③ 未读计数索引：未读查询固定为
--    WHERE session_id = ? AND read_status = 0 AND sender_type <> ?
--    会话列表批量统计为 ... AND session_id IN (...) GROUP BY session_id，故按 (session_id, read_status) 建索引。
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = 'db_chat'
      AND TABLE_NAME = 'chat_message'
      AND INDEX_NAME = 'idx_session_read'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE chat_message ADD INDEX idx_session_read (session_id, read_status)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SELECT CONCAT('chat_message 已读字段就绪；AI消息置为已读=',
              (SELECT COUNT(*) FROM chat_message WHERE sender_type = 'ai'),
              '，未读总量=',
              (SELECT COUNT(*) FROM chat_message WHERE read_status = 0),
              '，总计=', (SELECT COUNT(*) FROM chat_message)) AS result;
