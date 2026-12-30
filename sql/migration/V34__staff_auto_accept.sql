-- V34: 客服自动接单开关（与 Staff.java autoAccept 字段对齐）
-- 库: db_staff
-- 用法: docker exec -i scs-mysql mysql -uroot -proot123 < sql/migration/V34__staff_auto_accept.sql
-- 说明: 仓库历史 SQL 漏写该列，现有库已手工补列；本脚本幂等可重复执行，用于新库初始化与存量库补跑。

SET NAMES utf8mb4;
USE db_staff;

SET @exist := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = 'db_staff' AND TABLE_NAME = 'staff' AND COLUMN_NAME = 'auto_accept');
SET @sql := IF(@exist = 0,
    'ALTER TABLE `staff` ADD COLUMN `auto_accept` TINYINT(1) NOT NULL DEFAULT 1 COMMENT ''自动接单开关：1-开启，0-关闭'' AFTER `online_status`',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SELECT CONCAT('staff.auto_accept 字段就绪，客服总数=', COUNT(*)) AS result FROM `staff`;
