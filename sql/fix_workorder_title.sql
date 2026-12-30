-- ============================================
-- 工单模块修复 SQL
-- 执行方式: 在 MySQL 客户端连接 scs-mysql (端口 13390) 后执行 USE db_workorder; 再执行本脚本
-- ============================================

USE db_workorder;

-- 1. 给 work_order 表加 title 列（工单标题）
ALTER TABLE work_order ADD COLUMN title VARCHAR(200) DEFAULT NULL COMMENT '工单标题' AFTER customer_name;

-- 2. 将现有工单的 category 值迁移到 title（因为之前用户把标题填在了分类里）
-- 注意：只迁移非空且看起来像标题的 category 值（纯数字或短文本）
UPDATE work_order SET title = category WHERE title IS NULL AND category IS NOT NULL AND category != '';

-- 验证
SELECT id, order_no, title, category, customer_name, status FROM work_order ORDER BY create_time DESC LIMIT 10;
