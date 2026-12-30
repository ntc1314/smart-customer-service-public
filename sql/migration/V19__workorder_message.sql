-- V11 工单对话消息表：对客可见回复 + 客户留言会话线程
-- 放在 db_workorder 库，与 work_order 同库
USE db_workorder;

CREATE TABLE IF NOT EXISTS `work_order_message` (
    `id`          BIGINT       NOT NULL                COMMENT '消息ID',
    `order_id`    BIGINT       NOT NULL                COMMENT '工单ID',
    `sender_type` VARCHAR(20)  NOT NULL                COMMENT '发送方：CUSTOMER/STAFF/AI/SYSTEM',
    `sender_id`   VARCHAR(64)  DEFAULT NULL            COMMENT '发送方用户ID',
    `sender_name` VARCHAR(64)  DEFAULT NULL            COMMENT '发送方名称',
    `content`     TEXT                                 COMMENT '消息内容',
    `is_internal` TINYINT      NOT NULL DEFAULT 0      COMMENT '是否内部备注：0=对客可见，1=仅客服可见',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '发送时间',
    PRIMARY KEY (`id`),
    KEY `idx_order_id` (`order_id`),
    KEY `idx_order_internal` (`order_id`, `is_internal`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单对话消息表';
