-- V26: 管理员重置密码方案B——sys_user 增加"强制下次登录改密"标记列
-- 背景：resetPasswordByAdmin 重置后置 must_change_password=1，
--       login() 返回该标志，前端强制弹改密框；用户主动改密后清除为 0。
-- 注意：不补此列，service-auth 的 INSERT/UPDATE 会报 Unknown column 'must_change_password'。

USE db_auth;

-- 幂等：列不存在才加
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_auth' AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'must_change_password');
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE `sys_user` ADD COLUMN `must_change_password` TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''是否强制下次登录改密：1-是（管理员重置后标记）'' AFTER `status`',
    'SELECT ''sys_user.must_change_password already exists, skip DDL''');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 验证
SHOW COLUMNS FROM `sys_user` LIKE 'must_change_password';
