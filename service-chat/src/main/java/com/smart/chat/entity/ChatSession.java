package com.smart.chat.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 聊天会话实体
 */
@Data
@TableName("chat_session")
public class ChatSession implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 会话ID（UUID） */
    private String sessionId;

    /** 客户ID */
    private Long customerId;

    /** 客户姓名 */
    private String customerName;

    /** 客服ID */
    private Long staffId;

    /** 客服姓名 */
    private String staffName;

    /** 接入客服的登录账号：人工接入成功提示需向访客展示 */
    private String staffAccount;

    /** 会话类型：ai, human */
    private String type;

    /** 状态：waiting, active, closed */
    private String status;

    /** 渠道：web, app, wechat */
    private String channel;

    /** 技能组：用于转人工时优先分配同组空闲客服 */
    private String skillGroup;

    /** 最后一条客户消息时间：active 会话空闲超时判断依据 */
    private LocalDateTime lastMessageTime;

    /** 进入人工排队的时间：用于 FIFO 排序与排队超时判断 */
    private LocalDateTime queuedAt;

    /**
     * 转人工来源：manual-访客手动点击，ai-AI 自动判定。
     * 只有本字段有值时，会话才属于「发生过转人工行为」，才允许进入客服排队列表。
     */
    private String transferSource;

    /**
     * AI 自动转人工且系统开启「客服确认」时，等待确认的目标客服。
     * 该客服此时尚未真正接入会话。
     */
    private Long pendingStaffId;

    /** 已拒绝接待本会话的客服ID（逗号分隔），避免同一会话反复弹给同一个客服。 */
    private String rejectedStaffIds;

    /**
     * AI 转人工时生成的转接摘要（客户意图 + AI 已尝试 + 为何需人工），
     * 供客服一眼了解上下文，无需翻阅完整 AI 对话记录。
     */
    private String transferSummary;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 结束时间 */
    private LocalDateTime endTime;

    /**
     * 未读消息数（非持久字段，不落库）。
     *
     * <p>由会话列表接口按「调用者角色」统计填充：客服视角统计客户发来的未读消息，
     * 客户视角统计客服发来的未读消息（AI 消息落库即已读，不计入）。
     * 详情/写操作接口不填充本字段（保持 null），前端不得把 null 当成 0 使用。
     */
    @TableField(exist = false)
    private Integer unread;
}