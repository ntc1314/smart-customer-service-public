-- V10: ai_config table (runtime LLM config) + intent_record.reason column
-- Task: 管理员 AI 设置页（降级原因 / 模式切换 / API 可编辑）
--
-- ai_config 存可运行时修改的大模型配置。value 初始为空串，运行时空值回退到
-- LlmProperties（.env 注入），管理员在"AI 设置"页保存后以 DB 值为准，无需重启。
--
-- Idempotent by design. Safe to run repeatedly, and safe on both execution paths:
--   Path A (fresh init): mounted into /docker-entrypoint-initdb.d/ via docker-compose.yml
--   Path B (existing volume): run manually with
--     docker exec -i scs-mysql mysql -uroot -proot123 db_ai < sql/migration/V10__ai_config_reason.sql
--   NOTE: use Git Bash shell redirection (<). Do NOT use PowerShell Get-Content pipes.

USE db_ai;

-- 1) ai_config table
CREATE TABLE IF NOT EXISTS `ai_config` (
    `id` BIGINT NOT NULL COMMENT '配置ID',
    `config_key` VARCHAR(128) NOT NULL COMMENT '配置键，与 LlmProperties 前缀 llm. 对应',
    `config_value` VARCHAR(1024) DEFAULT NULL COMMENT '配置值，空表示回退到环境变量',
    `description` VARCHAR(256) DEFAULT NULL COMMENT '配置说明',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ai_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 运行时配置表';

-- 2) default rows. Empty value => fall back to env. Use INSERT IGNORE so this file is rerunnable.
INSERT IGNORE INTO `ai_config` (`id`, `config_key`, `config_value`, `description`) VALUES
(1,  'llm.enabled',      '', '是否启用大模型主通道。false 时直接走 TF-IDF 知识库'),
(2,  'llm.base-url',     '', '服务商基址，如 https://api.deepseek.com（可带 /v1）'),
(3,  'llm.model',        '', '模型名，如 deepseek-chat'),
(4,  'llm.api-key',      '', 'API 密钥（仅保存时写入，读取接口返回掩码）'),
(5,  'llm.timeout-ms',   '', '单次请求超时（毫秒），超时即降级'),
(6,  'llm.max-tokens',   '', '生成上限'),
(7,  'llm.temperature',  '', '采样温度'),
(8,  'llm.context-limit', '', '拼进提示词的知识条目上限');

-- 3) intent_record.reason column (degradation reason, only added when absent)
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'db_ai'
      AND TABLE_NAME = 'intent_record'
      AND COLUMN_NAME = 'reason'
);

SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE intent_record ADD COLUMN reason VARCHAR(300) NULL COMMENT ''degradation reason, e.g. LLM:TIMEOUT''',
    'SELECT 1');

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
