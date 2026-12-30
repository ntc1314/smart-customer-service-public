-- ============================================================
-- V6：人工转接业务流程改造（修复「虚假排队」「忙碌接入」两个 BUG）
--
-- 幂等设计：本脚本可重复执行，已存在/已初始化时自动跳过，不会报错。
--
-- 字段说明（只描述业务含义，不绑定具体实现命名）：
--   transfer_source    记录"是谁发起的转人工"，用于区分访客手动与 AI 自动两种交互；
--   pending_staff_id   AI 自动转人工且开启"客服确认"开关时，等待确认的目标客服；
--   rejected_staff_ids 已拒绝该会话的客服，避免同一会话反复弹给同一个客服；
--   last_assign_time   客服最近一次被分配会话的时间，用于"空闲等待最久的客服优先"。
-- ============================================================

SET NAMES utf8mb4;

-- ---------- 1. 会话表：转人工过程字段 ----------
SET @ddl := (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `db_chat`.`chat_session`
            ADD COLUMN `transfer_source` VARCHAR(16) DEFAULT NULL COMMENT ''转人工来源：manual-访客手动，ai-AI自动判定'' AFTER `queued_at`,
            ADD COLUMN `pending_staff_id` BIGINT DEFAULT NULL COMMENT ''AI转人工待客服确认的目标客服ID'' AFTER `transfer_source`,
            ADD COLUMN `rejected_staff_ids` VARCHAR(255) DEFAULT NULL COMMENT ''已拒绝接待该会话的客服ID，逗号分隔'' AFTER `pending_staff_id`,
            ADD KEY `idx_transfer_pending` (`pending_staff_id`)',
        'DO 0')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat' AND TABLE_NAME = 'chat_session' AND COLUMN_NAME = 'transfer_source'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 1.1 会话表：接入客服账号（接入成功提示文案需要展示） ----------
SET @ddl := (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `db_chat`.`chat_session`
            ADD COLUMN `staff_account` VARCHAR(64) DEFAULT NULL COMMENT ''接入客服的登录账号，用于向访客展示'' AFTER `staff_name`',
        'DO 0')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_chat' AND TABLE_NAME = 'chat_session' AND COLUMN_NAME = 'staff_account'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 2. 客服表：分配时间，用于「空闲等待最久优先」分配 ----------
SET @ddl := (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE `db_staff`.`staff`
            ADD COLUMN `last_assign_time` DATETIME DEFAULT NULL COMMENT ''最近一次被分配会话的时间'' AFTER `current_session_count`,
            ADD KEY `idx_staff_assign` (`online_status`, `current_session_count`, `last_assign_time`)',
        'DO 0')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_staff' AND TABLE_NAME = 'staff' AND COLUMN_NAME = 'last_assign_time'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------- 3. 全局配置：AI 移交人工是否需要客服确认 ----------
-- 取值："true" 需要客服点确认才接入；"false" 有空闲客服时直接分配。
-- 默认 false：保证升级后行为与改造前一致（不会因客服未点确认导致客户无人接待）。
INSERT INTO `db_auth`.`system_config` (`id`, `config_key`, `config_value`, `description`)
SELECT * FROM (
    SELECT IFNULL(MAX(`id`), 0) + 1 AS nid,
           'chat.ai_transfer_need_confirm' AS k,
           'false' AS v,
           'AI移交人工是否需要客服确认：true-弹出确认框等待客服确认，false-直接分配给空闲客服' AS d
    FROM `db_auth`.`system_config`
) AS src
WHERE NOT EXISTS (
    SELECT 1 FROM `db_auth`.`system_config` WHERE `config_key` = 'chat.ai_transfer_need_confirm'
);

-- ---------- 4. 存量数据兜底：清理「从未转人工却带着排队时间」的历史脏数据 ----------
-- 老数据中 type=ai 且 status=waiting 的会话是纯 AI 对话，不应出现在客服排队列表。
-- 修复后由代码保证：只有发生转人工动作才会置为 type=human，此处仅清理历史脏数据。
UPDATE `db_chat`.`chat_session`
SET `queued_at` = NULL
WHERE `type` = 'ai'
  AND `status` = 'waiting'
  AND `queued_at` IS NOT NULL;

-- ---------- 5. 结果校验 ----------
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, COLUMN_COMMENT
FROM information_schema.COLUMNS
WHERE (TABLE_SCHEMA = 'db_chat' AND TABLE_NAME = 'chat_session'
       AND COLUMN_NAME IN ('transfer_source', 'pending_staff_id', 'rejected_staff_ids', 'staff_account'))
   OR (TABLE_SCHEMA = 'db_staff' AND TABLE_NAME = 'staff' AND COLUMN_NAME = 'last_assign_time')
ORDER BY TABLE_NAME, COLUMN_NAME;

SELECT `config_key`, `config_value`, `description`
FROM `db_auth`.`system_config`
WHERE `config_key` = 'chat.ai_transfer_need_confirm';
