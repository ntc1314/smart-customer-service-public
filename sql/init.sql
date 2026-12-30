-- =============================================
-- 智能客服系统数据库初始化脚本
-- =============================================

-- 确保客户端以 UTF-8 发送 SQL，防止 init.sql 中的中文字节被按 latin1 解释
-- 从而避免 cp1252 双重编码（MySQL 的 latin1 实现等价于 cp1252）
SET NAMES utf8mb4;

-- 创建数据库
CREATE DATABASE IF NOT EXISTS db_auth DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS db_staff DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS db_workorder DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS db_customer DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS db_chat DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS db_ai DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE db_auth;

-- 系统用户表
CREATE TABLE IF NOT EXISTS `sys_user` (
    `id` BIGINT NOT NULL COMMENT '用户ID',
    `username` VARCHAR(64) NOT NULL COMMENT '用户名',
    `password` VARCHAR(255) NOT NULL COMMENT '密码（BCrypt加密）',
    `real_name` VARCHAR(64) DEFAULT NULL COMMENT '真实姓名',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `email` VARCHAR(128) DEFAULT NULL COMMENT '邮箱',
    `role` VARCHAR(32) NOT NULL DEFAULT 'customer' COMMENT '角色：admin, staff, customer',
    `status` INT NOT NULL DEFAULT 1 COMMENT '状态：1-启用，0-禁用',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`),
    KEY `idx_phone` (`phone`),
    KEY `idx_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户表';

-- 初始管理员（密码: admin123, BCrypt加密）
INSERT INTO `sys_user` (`id`, `username`, `password`, `real_name`, `phone`, `email`, `role`, `status`) VALUES
(1, 'admin', '$2a$10$KYd9yZ5XibiNl4p765L9WeR.gkNCCr8h/C.Kb8WJBeVwYS95jkDmK', '系统管理员', '13800000001', 'admin@smart.com', 'admin', 1);
#-管理员2密码：admin2
-- =============================================

USE db_staff;

-- 客服人员表
CREATE TABLE IF NOT EXISTS `staff` (
    `id` BIGINT NOT NULL COMMENT '客服ID',
    `user_id` BIGINT DEFAULT NULL COMMENT '关联系统用户ID',
    `username` VARCHAR(64) DEFAULT NULL COMMENT '用户名',
    `real_name` VARCHAR(64) DEFAULT NULL COMMENT '真实姓名',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `email` VARCHAR(128) DEFAULT NULL COMMENT '邮箱',
    `status` INT NOT NULL DEFAULT 1 COMMENT '状态：1-启用，0-禁用',
    `skill_group` VARCHAR(64) DEFAULT NULL COMMENT '技能组',
    `max_session_count` INT NOT NULL DEFAULT 10 COMMENT '最大会话数',
    `current_session_count` INT NOT NULL DEFAULT 0 COMMENT '当前会话数',
    `online_status` VARCHAR(20) NOT NULL DEFAULT 'offline' COMMENT '在线状态：online, offline, busy',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_skill_group` (`skill_group`),
    KEY `idx_online_status` (`online_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客服人员表';

-- 客服绩效表
CREATE TABLE IF NOT EXISTS `staff_performance` (
    `id` BIGINT NOT NULL COMMENT '绩效ID',
    `staff_id` BIGINT NOT NULL COMMENT '客服ID',
    `staff_name` VARCHAR(64) DEFAULT NULL COMMENT '客服姓名',
    `date` DATE NOT NULL COMMENT '日期',
    `session_count` INT DEFAULT 0 COMMENT '会话数',
    `avg_response_time` DECIMAL(10,2) DEFAULT NULL COMMENT '平均响应时间（秒）',
    `avg_session_duration` DECIMAL(10,2) DEFAULT NULL COMMENT '平均会话时长（秒）',
    `resolve_rate` DECIMAL(5,2) DEFAULT NULL COMMENT '解决率（%）',
    `satisfaction_rate` DECIMAL(5,2) DEFAULT NULL COMMENT '满意度评分',
    `transfer_to_human_rate` DECIMAL(5,2) DEFAULT NULL COMMENT '转人工率（%）',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_staff_id` (`staff_id`),
    KEY `idx_date` (`date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客服绩效表';

-- =============================================

USE db_workorder;

-- 工单表
CREATE TABLE IF NOT EXISTS `work_order` (
    `id` BIGINT NOT NULL COMMENT '工单ID',
    `order_no` VARCHAR(32) NOT NULL COMMENT '工单编号',
    `customer_id` BIGINT DEFAULT NULL COMMENT '客户ID',
    `customer_name` VARCHAR(64) DEFAULT NULL COMMENT '客户姓名',
    `title` VARCHAR(200) DEFAULT NULL COMMENT '工单标题',
    `category` VARCHAR(64) DEFAULT NULL COMMENT '工单分类',
    `priority` VARCHAR(20) NOT NULL DEFAULT 'medium' COMMENT '优先级：low, medium, high, urgent',
    `description` TEXT COMMENT '问题描述',
    `related_chat_id` VARCHAR(64) DEFAULT NULL COMMENT '关联聊天会话ID',
    `handler` VARCHAR(64) DEFAULT NULL COMMENT '处理人',
    `transfer_reason` VARCHAR(500) DEFAULT NULL COMMENT '转派原因',
    `status` VARCHAR(20) NOT NULL DEFAULT 'pending' COMMENT '状态：pending, processing, transferred, resolved, closed',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `resolve_time` DATETIME DEFAULT NULL COMMENT '解决时间',
    `close_time` DATETIME DEFAULT NULL COMMENT '关闭时间',
    `response_deadline` DATETIME DEFAULT NULL COMMENT '首次响应截止时间（SLA）',
    `resolve_deadline` DATETIME DEFAULT NULL COMMENT '解决截止时间（SLA）',
    `sla_status` VARCHAR(16) NOT NULL DEFAULT 'normal' COMMENT 'SLA状态：normal-正常, warning-临近超时, overdue-已超时',
    `escalated` TINYINT NOT NULL DEFAULT 0 COMMENT '是否已超时升级通知主管：0-否,1-是',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_customer_id` (`customer_id`),
    KEY `idx_handler` (`handler`),
    KEY `idx_status` (`status`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单表';

-- 工单操作日志表
CREATE TABLE IF NOT EXISTS `work_order_log` (
    `id` BIGINT NOT NULL COMMENT '日志ID',
    `order_id` BIGINT NOT NULL COMMENT '工单ID',
    `operator` VARCHAR(64) DEFAULT NULL COMMENT '操作人',
    `action` VARCHAR(64) NOT NULL COMMENT '操作类型',
    `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_order_id` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单操作日志表';

-- =============================================

USE db_customer;

-- 客户表
CREATE TABLE IF NOT EXISTS `customer` (
    `id` BIGINT NOT NULL COMMENT '客户ID',
    `name` VARCHAR(64) NOT NULL COMMENT '客户姓名',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `email` VARCHAR(128) DEFAULT NULL COMMENT '邮箱',
    `source` VARCHAR(32) DEFAULT NULL COMMENT '来源',
    `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_phone` (`phone`),
    KEY `idx_email` (`email`),
    KEY `idx_source` (`source`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户表';

-- 客户满意度评价表
CREATE TABLE IF NOT EXISTS `customer_feedback` (
    `id` BIGINT NOT NULL COMMENT '评价ID',
    `session_id` VARCHAR(64) NOT NULL COMMENT '关联会话ID',
    `workorder_id` BIGINT DEFAULT NULL COMMENT '关联工单ID',
    `customer_id` BIGINT NOT NULL COMMENT '客户ID',
    `staff_id` BIGINT DEFAULT NULL COMMENT '被评价客服ID',
    `rating` INT NOT NULL COMMENT '评分：1-5',
    `comment` VARCHAR(500) DEFAULT NULL COMMENT '评价内容',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_session_id` (`session_id`),
    KEY `idx_customer_id` (`customer_id`),
    KEY `idx_staff_id` (`staff_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户满意度评价表';

-- 客户投诉记录表（V27 客户服务全记录）
CREATE TABLE IF NOT EXISTS `customer_complaint` (
    `id` BIGINT NOT NULL COMMENT '投诉ID（雪花ID）',
    `customer_id` BIGINT NOT NULL COMMENT '客户ID',
    `title` VARCHAR(128) NOT NULL COMMENT '投诉标题',
    `content` VARCHAR(1000) NOT NULL COMMENT '投诉内容',
    `session_id` VARCHAR(64) DEFAULT NULL COMMENT '关联会话ID（可空）',
    `workorder_id` BIGINT DEFAULT NULL COMMENT '关联工单ID（可空）',
    `status` VARCHAR(20) NOT NULL DEFAULT 'pending' COMMENT '状态：pending-待处理, processing-处理中, resolved-已解决, closed-已关闭',
    `handler_name` VARCHAR(64) DEFAULT NULL COMMENT '处理人姓名',
    `reply` VARCHAR(1000) DEFAULT NULL COMMENT '处理回复',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_complaint_customer_id` (`customer_id`),
    KEY `idx_complaint_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户投诉记录表';

-- 客户回访记录表（V27 客户服务全记录）
CREATE TABLE IF NOT EXISTS `customer_follow_up` (
    `id` BIGINT NOT NULL COMMENT '回访ID（雪花ID）',
    `customer_id` BIGINT NOT NULL COMMENT '客户ID',
    `related_type` VARCHAR(20) DEFAULT NULL COMMENT '关联类型：session-会话, workorder-工单, complaint-投诉',
    `related_id` VARCHAR(64) DEFAULT NULL COMMENT '关联对象ID（会话UUID/工单ID/投诉ID）',
    `content` VARCHAR(1000) NOT NULL COMMENT '回访内容',
    `reason` VARCHAR(500) DEFAULT NULL COMMENT '差评/问题原因',
    `measure` VARCHAR(500) DEFAULT NULL COMMENT '处理措施',
    `result` VARCHAR(500) DEFAULT NULL COMMENT '回访结果',
    `status` VARCHAR(20) NOT NULL DEFAULT 'planned' COMMENT '状态：planned-待回访, done-已完成',
    `source` VARCHAR(16) NOT NULL DEFAULT 'manual' COMMENT '来源：manual-手动创建, bad_review-差评自动生成',
    `visitor_name` VARCHAR(64) DEFAULT NULL COMMENT '回访人姓名',
    `visit_time` DATETIME DEFAULT NULL COMMENT '回访时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_followup_customer_id` (`customer_id`),
    KEY `idx_followup_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户回访记录表';

-- =============================================

USE db_chat;

-- 聊天会话表
CREATE TABLE IF NOT EXISTS `chat_session` (
    `id` BIGINT NOT NULL COMMENT '会话ID',
    `session_id` VARCHAR(64) NOT NULL COMMENT '会话UUID',
    `customer_id` BIGINT DEFAULT NULL COMMENT '客户ID',
    `customer_name` VARCHAR(64) DEFAULT NULL COMMENT '客户姓名',
    `staff_id` BIGINT DEFAULT NULL COMMENT '客服ID',
    `staff_name` VARCHAR(64) DEFAULT NULL COMMENT '客服姓名',
    `staff_account` VARCHAR(64) DEFAULT NULL COMMENT '接入客服的登录账号，用于向访客展示',
    `type` VARCHAR(10) NOT NULL DEFAULT 'ai' COMMENT '会话类型：ai, human',
    `status` VARCHAR(20) NOT NULL DEFAULT 'waiting' COMMENT '状态：waiting, active, closed',
    `channel` VARCHAR(20) DEFAULT 'web' COMMENT '渠道：web, app, wechat',
    `queued_at` DATETIME DEFAULT NULL COMMENT '进入人工排队的时间：FIFO 排序与排队超时判断',
    `transfer_source` VARCHAR(16) DEFAULT NULL COMMENT '转人工来源：manual-访客手动，ai-AI自动判定',
    `pending_staff_id` BIGINT DEFAULT NULL COMMENT 'AI转人工待客服确认的目标客服ID',
    `rejected_staff_ids` VARCHAR(255) DEFAULT NULL COMMENT '已拒绝接待该会话的客服ID，逗号分隔',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `end_time` DATETIME DEFAULT NULL COMMENT '结束时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_session_id` (`session_id`),
    KEY `idx_customer_id` (`customer_id`),
    KEY `idx_staff_id` (`staff_id`),
    KEY `idx_status` (`status`),
    KEY `idx_transfer_pending` (`pending_staff_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天会话表';

-- 聊天消息表
CREATE TABLE IF NOT EXISTS `chat_message` (
    `id` BIGINT NOT NULL COMMENT '消息ID',
    `session_id` VARCHAR(64) NOT NULL COMMENT '会话ID',
    `sender_type` VARCHAR(20) NOT NULL COMMENT '发送者类型：customer, staff, ai',
    `sender_id` BIGINT DEFAULT NULL COMMENT '发送者ID',
    `content` TEXT NOT NULL COMMENT '消息内容',
    `original_content` TEXT DEFAULT NULL COMMENT '撤回前的原始内容（审计）',
    `recalled` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已撤回',
    `recalled_at` DATETIME DEFAULT NULL COMMENT '撤回时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_session_id` (`session_id`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天消息表';

-- =============================================

USE db_ai;

-- 知识库表
CREATE TABLE IF NOT EXISTS `knowledge_base` (
    `id` BIGINT NOT NULL COMMENT '知识ID',
    `question` VARCHAR(500) NOT NULL COMMENT '问题',
    `answer` TEXT NOT NULL COMMENT '答案',
    `category` VARCHAR(64) DEFAULT NULL COMMENT '分类',
    `keywords` VARCHAR(500) DEFAULT NULL COMMENT '关键词（逗号分隔）',
    `status` INT NOT NULL DEFAULT 1 COMMENT '状态：1-启用，0-禁用',
    `review_status` VARCHAR(16) NOT NULL DEFAULT 'published' COMMENT '审核状态：draft-草稿, pending-待审核, published-已发布',
    `version` INT NOT NULL DEFAULT 1 COMMENT '当前版本号',
    `review_remark` VARCHAR(500) DEFAULT NULL COMMENT '审核意见/驳回原因',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_category` (`category`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库表';

-- 知识条目版本历史表（审核发布/回滚留存快照，V29）
CREATE TABLE IF NOT EXISTS `knowledge_version` (
    `id` BIGINT NOT NULL COMMENT '版本记录ID',
    `knowledge_id` BIGINT NOT NULL COMMENT '知识条目ID',
    `version` INT NOT NULL COMMENT '版本号',
    `question` VARCHAR(500) DEFAULT NULL COMMENT '标准问法（快照）',
    `answer` TEXT COMMENT '答案（快照）',
    `category` VARCHAR(64) DEFAULT NULL COMMENT '分类（快照）',
    `keywords` VARCHAR(500) DEFAULT NULL COMMENT '关键词（快照）',
    `status` INT DEFAULT NULL COMMENT '启用状态（快照）',
    `review_status` VARCHAR(16) DEFAULT NULL COMMENT '审核状态（快照）',
    `change_type` VARCHAR(16) DEFAULT NULL COMMENT '变更类型：publish-发布, rollback-回滚',
    `operator` VARCHAR(64) DEFAULT NULL COMMENT '操作人',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '记录时间',
    PRIMARY KEY (`id`),
    KEY `idx_kv_knowledge_id` (`knowledge_id`),
    KEY `idx_kv_version` (`knowledge_id`, `version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识条目版本历史表';

-- 意图识别记录表
CREATE TABLE IF NOT EXISTS `intent_record` (
    `id` BIGINT NOT NULL COMMENT '记录ID',
    `session_id` VARCHAR(64) DEFAULT NULL COMMENT '会话ID',
    `customer_message` TEXT COMMENT '客户消息',
    `recognized_intent` VARCHAR(64) DEFAULT NULL COMMENT '识别的意图',
    `confidence` DECIMAL(6,4) DEFAULT NULL COMMENT '置信度',
    `response_content` TEXT COMMENT '回复内容',
    `is_transferred_to_human` INT DEFAULT 0 COMMENT '是否转人工：1-是，0-否',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_session_id` (`session_id`),
    KEY `idx_intent` (`recognized_intent`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='意图识别记录表';

-- 初始知识库数据
INSERT INTO `knowledge_base` (`id`, `question`, `answer`, `category`, `keywords`, `status`) VALUES
(1, '如何重置密码？', '您可以通过以下步骤重置密码：\n1. 在登录页面点击"忘记密码"\n2. 输入您的注册手机号或邮箱\n3. 获取验证码并输入\n4. 设置新密码\n如仍有问题，请联系人工客服。', '账号问题', '密码,重置,忘记密码,修改密码,找回密码', 1),
(2, '如何修改个人信息？', '修改个人信息的步骤：\n1. 登录后进入"个人中心"\n2. 点击"编辑资料"\n3. 修改需要更改的信息\n4. 点击"保存"完成修改', '账号问题', '个人信息,修改,编辑,资料,更新', 1),
(3, '如何注销账号？', '如需注销账号，请按以下步骤操作：\n1. 进入"个人中心"-"账号安全"\n2. 点击"注销账号"\n3. 确认注销（注意：注销后数据将不可恢复）\n如有疑问，建议先联系人工客服确认。', '账号问题', '注销,删除账号,关闭账号,注销账号', 1),
(4, '你们的产品有哪些？', '我们提供以下产品和服务：\n1. 智能客服系统 - AI驱动的客户服务解决方案\n2. 工单管理系统 - 高效的工单流转和处理\n3. 客户关系管理 - 全面的客户信息管理\n4. 数据分析平台 - 深度业务数据洞察', '产品咨询', '产品,服务,功能,介绍', 1),
(5, '产品价格是多少？', '我们的产品采用灵活的定价方案：\n1. 基础版：适合小型企业，按月订阅\n2. 专业版：适合中型企业，按年付费更优惠\n3. 企业版：支持定制化，请联系销售获取报价\n如需详细了解，请联系我们的销售团队：400-XXX-XXXX', '产品咨询', '价格,费用,多少钱,收费,报价,套餐', 1),
(6, '如何申请试用？', '申请试用非常简单：\n1. 访问官网，点击"免费试用"\n2. 注册企业信息\n3. 选择需要试用的产品\n4. 试用期为14天，无需绑定信用卡\n试用期间享受完整功能，到期后可选择升级。', '产品咨询', '试用,免费,体验,申请,注册', 1),
(7, '退款政策是什么？', '我们的退款政策如下：\n1. 购买后7天内可无理由申请全额退款\n2. 超过7天但未使用核心功能，可申请部分退款\n3. 已使用超过30天，不支持退款\n4. 退款将在3-5个工作日内原路退回\n如需申请退款，请联系人工客服。', '售后问题', '退款,退费,退货,退钱', 1),
(8, '如何联系人工客服？', '您可以通过以下方式联系人工客服：\n1. 在线客服：点击页面右下角的聊天图标\n2. 电话客服：400-XXX-XXXX（工作时间 9:00-18:00）\n3. 邮箱：support@smart.com\n我们将在最快的时间内为您服务。', '售后服务', '人工客服,联系,电话,邮箱,投诉', 1),
(9, '系统支持哪些浏览器？', '我们的系统支持以下主流浏览器：\n1. Chrome 80+ (推荐)\n2. Firefox 78+\n3. Safari 13+\n4. Edge 80+\n建议使用最新版本的 Chrome 浏览器以获得最佳体验。', '技术支持', '浏览器,兼容,Chrome,Firefox,Safari,Edge', 1),
(10, '数据安全如何保障？', '我们非常重视数据安全，采取以下措施：\n1. 数据传输采用TLS 1.3加密\n2. 数据存储采用AES-256加密\n3. 通过ISO 27001信息安全管理体系认证\n4. 定期进行安全审计和渗透测试\n5. 支持数据备份和灾备方案', '技术支持', '安全,加密,隐私,数据保护,ISO,认证', 1);

-- =============================================
-- 系统配置表（db_auth）
-- =============================================
USE db_auth;

CREATE TABLE IF NOT EXISTS `system_config` (
    `id` BIGINT NOT NULL COMMENT '配置ID',
    `config_key` VARCHAR(128) NOT NULL COMMENT '配置键',
    `config_value` VARCHAR(1024) NOT NULL COMMENT '配置值',
    `description` VARCHAR(256) DEFAULT NULL COMMENT '配置说明',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统配置表';

-- 初始系统配置
-- chat.quick_replies 供客服工作台的快捷回复栏读取，值必须是 JSON 数组，
-- 每个元素含 id / title / content 三个字段（前端 ChatWorkbench 按这三个字段渲染）。
-- 用 INSERT IGNORE 保证本文件可重复执行。
INSERT IGNORE INTO `system_config` (`id`, `config_key`, `config_value`, `description`) VALUES
(1, 'chat.quick_replies', '[{"id":1,"title":"欢迎语","content":"您好，很高兴为您服务，请问有什么可以帮您？"},{"id":2,"title":"请稍等","content":"请您稍等，我马上为您查询。"},{"id":3,"title":"已受理","content":"您的问题已受理，我们会尽快处理并回复您。"},{"id":4,"title":"结束语","content":"感谢您的咨询，祝您生活愉快！"}]', '客服快捷回复模板');
