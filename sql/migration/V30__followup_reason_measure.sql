-- V30: 差评回访闭环——回访记录增加「差评原因 / 处理措施」
-- 库: db_customer
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V30__followup_reason_measure.sql
-- 说明: 差评（satisfaction<=2）自动生成回访任务后，客服需记录原因、处理措施与回访结果。

SET NAMES utf8mb4;
USE db_customer;

-- 1) 差评原因（回访时向客户了解）
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_customer' AND TABLE_NAME = 'customer_follow_up' AND COLUMN_NAME = 'reason');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `customer_follow_up` ADD COLUMN `reason` VARCHAR(500) DEFAULT NULL COMMENT ''差评/问题原因'' AFTER `content`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2) 处理措施（客服采取的补救动作）
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_customer' AND TABLE_NAME = 'customer_follow_up' AND COLUMN_NAME = 'measure');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `customer_follow_up` ADD COLUMN `measure` VARCHAR(500) DEFAULT NULL COMMENT ''处理措施'' AFTER `reason`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3) 差评来源标记：便于后台筛出"由差评自动生成的待回访任务"
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_customer' AND TABLE_NAME = 'customer_follow_up' AND COLUMN_NAME = 'source');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `customer_follow_up` ADD COLUMN `source` VARCHAR(16) NOT NULL DEFAULT ''manual'' COMMENT ''来源：manual-手动创建, bad_review-差评自动生成'' AFTER `status`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SELECT CONCAT('回访表字段就绪，现有回访记录=', COUNT(*)) AS result FROM `customer_follow_up`;
