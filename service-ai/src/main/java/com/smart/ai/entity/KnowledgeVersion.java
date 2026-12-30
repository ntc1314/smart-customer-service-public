package com.smart.ai.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 知识条目版本历史（每次发布/回滚留存一份快照，可查看与恢复）
 */
@Data
@TableName("knowledge_version")
public class KnowledgeVersion implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 知识条目ID */
    private Long knowledgeId;

    /** 版本号 */
    private Integer version;

    /** 标准问法（快照） */
    private String question;

    /** 答案（快照） */
    private String answer;

    /** 分类（快照） */
    private String category;

    /** 关键词（快照） */
    private String keywords;

    /** 启用状态（快照） */
    private Integer status;

    /** 审核状态（快照） */
    private String reviewStatus;

    /** 变更类型：publish-发布, rollback-回滚 */
    private String changeType;

    /** 操作人 */
    private String operator;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
