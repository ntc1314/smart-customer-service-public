-- V33: 知识库增加「提交审核人」字段
-- 库: db_ai
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V33__knowledge_submitter.sql
-- 说明: 草稿提交审核时记录操作人，用于审计与"提交人≠审核人"校验。幂等可重复执行。

SET NAMES utf8mb4;
USE db_ai;

-- 提交审核人
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_ai' AND TABLE_NAME = 'knowledge_base' AND COLUMN_NAME = 'submitter');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `knowledge_base` ADD COLUMN `submitter` VARCHAR(64) DEFAULT NULL COMMENT ''提交审核人（草稿提交审核时记录）'' AFTER `review_remark`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SELECT CONCAT('知识库 submitter 字段就绪，知识条目总数=', COUNT(*)) AS result FROM `knowledge_base`;
