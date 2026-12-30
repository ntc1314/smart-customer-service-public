-- V28: 工单 SLA 时限与超时升级（倒计时 / 临近提醒 / 超时通知主管）
-- 库: db_workorder
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V28__workorder_sla.sql
-- 说明: MySQL 8 无 ADD COLUMN IF NOT EXISTS，用 INFORMATION_SCHEMA 判断实现幂等。

SET NAMES utf8mb4;
USE db_workorder;

-- 1) 首次响应截止时间
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_workorder' AND TABLE_NAME = 'work_order' AND COLUMN_NAME = 'response_deadline');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `work_order` ADD COLUMN `response_deadline` DATETIME DEFAULT NULL COMMENT ''首次响应截止时间（SLA）'' AFTER `close_time`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2) 解决截止时间
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_workorder' AND TABLE_NAME = 'work_order' AND COLUMN_NAME = 'resolve_deadline');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `work_order` ADD COLUMN `resolve_deadline` DATETIME DEFAULT NULL COMMENT ''解决截止时间（SLA）'' AFTER `response_deadline`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3) SLA 状态
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_workorder' AND TABLE_NAME = 'work_order' AND COLUMN_NAME = 'sla_status');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `work_order` ADD COLUMN `sla_status` VARCHAR(16) NOT NULL DEFAULT ''normal'' COMMENT ''SLA状态：normal-正常, warning-临近超时, overdue-已超时'' AFTER `resolve_deadline`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 4) 是否已超时升级（避免重复通知主管）
SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_workorder' AND TABLE_NAME = 'work_order' AND COLUMN_NAME = 'escalated');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `work_order` ADD COLUMN `escalated` TINYINT NOT NULL DEFAULT 0 COMMENT ''是否已超时升级通知主管：0-否,1-是'' AFTER `sla_status`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 5) 已存在的历史工单补算截止时间（按优先级：urgent 15m/4h, high 30m/8h, medium 2h/24h, low 8h/48h）
UPDATE `work_order`
SET `response_deadline` = DATE_ADD(`create_time`, INTERVAL
        CASE `priority` WHEN 'urgent' THEN 15 WHEN 'high' THEN 30 WHEN 'medium' THEN 120 ELSE 480 END MINUTE),
    `resolve_deadline` = DATE_ADD(`create_time`, INTERVAL
        CASE `priority` WHEN 'urgent' THEN 240 WHEN 'high' THEN 480 WHEN 'medium' THEN 1440 ELSE 2880 END MINUTE)
WHERE `response_deadline` IS NULL
  AND `status` IN ('pending', 'processing', 'transferred');

SELECT CONCAT('SLA 字段就绪，待处理工单数=', COUNT(*)) AS result
FROM `work_order` WHERE `status` IN ('pending', 'processing', 'transferred');
