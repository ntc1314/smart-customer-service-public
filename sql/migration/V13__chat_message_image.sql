-- 聊天消息支持图片：新增 content_type（消息类型）与 media_url（图片地址）两列。
-- 仅在列不存在时添加，可重复执行（适配 Docker 初始化脚本幂等）。
-- 目标库：db_chat（initdb 脚本无默认库，必须显式 USE，否则报 No database selected）

USE db_chat;

SET NAMES utf8mb4;

-- content_type：TEXT=纯文本（默认） / IMAGE=图片消息
SELECT COUNT(*) INTO @has_content_type
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'chat_message'
  AND COLUMN_NAME = 'content_type';

SET @sql_content_type = IF(@has_content_type = 0,
  'ALTER TABLE chat_message ADD COLUMN content_type VARCHAR(16) NOT NULL DEFAULT ''TEXT'' COMMENT ''消息类型 TEXT-文本 IMAGE-图片'' AFTER content',
  'SELECT 1');

PREPARE stmt FROM @sql_content_type;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- media_url：图片消息的访问地址（与 content 冗余存放同一 URL）
SELECT COUNT(*) INTO @has_media_url
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'chat_message'
  AND COLUMN_NAME = 'media_url';

SET @sql_media_url = IF(@has_media_url = 0,
  'ALTER TABLE chat_message ADD COLUMN media_url VARCHAR(512) NULL DEFAULT NULL COMMENT ''图片消息访问地址'' AFTER content_type',
  'SELECT 1');

PREPARE stmt FROM @sql_media_url;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
