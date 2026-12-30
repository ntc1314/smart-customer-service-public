package com.smart.chat.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 会话质检评分（规则质检结果，支持管理员人工复核）
 */
@Data
@TableName("session_quality")
public class SessionQuality implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String sessionId;

    private Long staffId;

    private String staffName;

    private Long customerId;

    private String customerName;

    /** 质检总分 0-100 */
    private Integer totalScore;

    /** 等级：excellent/good/pass/fail */
    private String grade;

    /** 问题项数量 */
    private Integer issueCount;

    /** 问题项 JSON 数组（每项含 rule/messageId/detail/deduct） */
    private String issues;

    /** 客户满意度（1-5，可空） */
    private Integer satisfaction;

    /** 复核状态：pending-待复核, reviewed-已复核 */
    private String reviewStatus;

    /** 复核人 */
    private String reviewer;

    /** 复核意见 */
    private String reviewRemark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
