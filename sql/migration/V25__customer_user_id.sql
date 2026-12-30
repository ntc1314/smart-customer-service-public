-- V25: 修复 customer 与 sys_user 脱钩
-- 背景：Customer 实体已含 userId 字段且注册链路（service-auth -> Feign POST /customer）
--       会写入 user_id，但 db_customer.customer 表缺该列，INSERT 报 Unknown column 'user_id'。
--       同时存量档案与 sys_user 无关联，需按当前快照回填。

USE db_customer;

-- 1. 补列 + 索引（幂等：列不存在才加）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_customer' AND TABLE_NAME = 'customer' AND COLUMN_NAME = 'user_id');
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE `customer` ADD COLUMN `user_id` BIGINT DEFAULT NULL COMMENT ''关联登录账号 sys_user.id'' AFTER `id`, ADD KEY `idx_user_id` (`user_id`)',
    'SELECT ''customer.user_id already exists, skip DDL''');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. 存量回填：历史注册流程以 sys_user.id 作为档案 id，三条档案 id 与账号 id 相等
UPDATE `customer` SET `user_id` = 2091245325126549505 WHERE id = 2091245325126549505; -- testuser100
UPDATE `customer` SET `user_id` = 2091246869100183553 WHERE id = 2091246869100183553; -- 222
UPDATE `customer` SET `user_id` = 2093655416810119170 WHERE id = 2093655416810119170; -- 1

-- 3. ntc 账号有登录无档案：补建档案（id 沿用账号 id，与历史模式一致）
INSERT INTO `customer` (`id`, `user_id`, `name`, `phone`, `email`, `vip_level`, `source`, `remark`)
SELECT 2089937487394725889, 2089937487394725889, 'ntc', '12345678910', '', 0, 'self-register', 'V25 补建：登录账号无档案'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `customer` WHERE id = 2089937487394725889);

-- 4. 验证
SELECT id, user_id, name, phone, source FROM `customer` WHERE user_id IS NOT NULL OR id = 2089937487394725889;
