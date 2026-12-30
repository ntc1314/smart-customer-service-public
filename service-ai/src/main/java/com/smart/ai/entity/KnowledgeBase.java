package com.smart.ai.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 知识库实体
 */
@Data
@TableName("knowledge_base")
public class KnowledgeBase implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 问题 */
    private String question;

    /** 答案 */
    private String answer;

    /** 分类 */
    private String category;

    /** 关键词（逗号分隔） */
    private String keywords;

    /** 状态：1-启用，0-禁用 */
    private Integer status;

    /** 审核状态：draft-草稿, pending-待审核, published-已发布（仅 published 参与 RAG 检索） */
    private String reviewStatus;

    /** 当前版本号（每次发布/回滚递增） */
    private Integer version;

    /** 审核意见/驳回原因 */
    private String reviewRemark;

    /** 提交审核人（草稿提交审核时记录，用于审计与自审拦截） */
    private String submitter;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}