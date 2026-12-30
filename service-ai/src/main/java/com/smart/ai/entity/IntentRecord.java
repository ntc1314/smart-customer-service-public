package com.smart.ai.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 意图识别记录实体
 */
@Data
@TableName("intent_record")
public class IntentRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 会话ID */
    private String sessionId;

    /** 客户消息 */
    private String customerMessage;

    /** 识别的意图 */
    private String recognizedIntent;

    /** 置信度 */
    private BigDecimal confidence;

    /** 回复内容 */
    private String responseContent;

    /** 是否转人工：1-是，0-否 */
    private Integer isTransferredToHuman;

    /**
     * 回答通道：LLM = 大模型主通道，TFIDF = 降级兜底通道。
     * 对应 sql/migration/V7__intent_record_source.sql 新增的 source 列。
     * 由 MyBatis-Plus 的 map-underscore-to-camel-case 自动映射，无需 @TableField。
     */
    private String source;

    /**
     * 降级原因，仅降级路径有值（如 "LLM:TIMEOUT - connect timed out"）。
     * 对应 sql/migration/V10__ai_config_reason.sql 新增的 reason 列。
     */
    private String reason;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}