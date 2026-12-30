package com.smart.chat.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.chat.entity.ChatMessage;

import java.util.List;

/**
 * 聊天消息服务接口
 */
public interface ChatMessageService extends IService<ChatMessage> {

    /**
     * 发送消息
     */
    ChatMessage sendMessage(ChatMessage message);

    /**
     * 获取会话的历史消息
     */
    List<ChatMessage> getHistoryMessages(String sessionId);

    /**
     * 获取会话的最近N条消息
     */
    List<ChatMessage> getRecentMessages(String sessionId, int limit);

    /** 删除指定会话的全部消息。 */
    boolean deleteBySessionId(String sessionId);

    /** 撤回一条消息，保留原始内容用于审计。 */
    ChatMessage recallMessage(Long id);

    /**
     * 把某会话中「对阅读者而言的对方未读消息」批量标记为已读（幂等）。
     *
     * @param sessionId  会话ID
     * @param readerRole 阅读者角色：customer 表示客户在读；staff/admin 均归一化为客服视角
     * @return 本次实际标记的条数；返回 0 表示无未读消息（调用方据此避免重复广播回执）
     */
    int markReadBySession(String sessionId, String readerRole);

    /**
     * 统计某会话对指定阅读者的未读消息数（用于未读角标）。
     */
    long countUnread(String sessionId, String readerRole);

    /**
     * 批量统计多个会话的未读数，避免会话列表逐条查询造成 N+1。
     *
     * @return sessionId -> 未读条数；无未读的会话不在 Map 中
     */
    java.util.Map<String, Long> countUnreadBySessions(java.util.Collection<String> sessionIds, String readerRole);
}
