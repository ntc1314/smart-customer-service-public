package com.smart.chat.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 聊天消息实体
 */
@Data
@TableName("chat_message")
public class ChatMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 会话ID */
    private String sessionId;

    /** 发送者类型：customer, staff, ai */
    private String senderType;

    /** 发送者ID */
    private Long senderId;

    /** 消息内容。文本消息存放正文；图片消息存放图片访问 URL。 */
    private String content;

    /**
     * 消息类型：TEXT-纯文本（默认）；IMAGE-图片消息。
     * 用于前端区分渲染文本还是图片，避免把图片 URL 当正文展示。
     */
    private String contentType;

    /**
     * 图片消息的访问地址（content_type=IMAGE 时有效）。
     * 与 content 字段冗余存储同一 URL，便于后端/前端按需取用。
     */
    private String mediaUrl;

    /** 撤回前的原始内容，仅用于后台审计，不返回给前端展示 */
    @JsonIgnore
    @TableField(exist = false)
    private String originalContent;

    /** 是否已撤回 */
    @TableField(exist = false)
    private Boolean recalled;

    /** 撤回时间 */
    @TableField(exist = false)
    private LocalDateTime recalledAt;

    /**
     * 已读状态：0-未读, 1-已读（指接收方是否已读）。
     * 用于发送方查看「已读」回执：客户发的消息 staff 读后变 1；客服发的消息 customer 读后变 1。
     * AI 消息在落库时直接置 1（AI 默认已读，不需要回执）。
     */
    private Integer readStatus;

    /** 接收方首次阅读时间 */
    private LocalDateTime readTime;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
