package com.smart.chat.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.chat.entity.ChatMessage;
import com.smart.chat.mapper.ChatMessageMapper;
import com.smart.chat.service.ChatMessageService;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 聊天消息服务实现
 */
@Slf4j
@Service
public class ChatMessageServiceImpl extends ServiceImpl<ChatMessageMapper, ChatMessage> implements ChatMessageService {

    private static final String RECALLED_CONTENT = "消息已撤回";

    @Override
    public ChatMessage sendMessage(ChatMessage message) {
        // 已读状态一律由服务端裁决，忽略上游（前端 / WS / Feign）传入的脏值：
        // ① AI 消息默认视为已读——AI 不阅读消息、不产生回执需求，若置为未读会让会话列表
        //    长期挂着一个永远消不掉的红点；
        // ② 其余新消息一律未读，等待接收方真正阅读后由 markReadBySession 置位。
        // 这里必须在 save 之前赋值：MyBatis-Plus 的字段填充发生在 insert 阶段，
        // 若在 save 之后再改内存对象，DB 与返回值会不一致（发送方会立刻看到「已读」）。
        boolean aiMessage = CommonConst.SENDER_TYPE_AI.equalsIgnoreCase(message.getSenderType());
        message.setReadStatus(aiMessage ? CommonConst.READ_STATUS_READ : CommonConst.READ_STATUS_UNREAD);
        message.setReadTime(aiMessage ? LocalDateTime.now() : null);

        this.save(message);
        log.debug("保存消息: sessionId={}, senderType={}, content={}",
                message.getSessionId(), message.getSenderType(),
                message.getContent() != null && message.getContent().length() > 50
                        ? message.getContent().substring(0, 50) + "..." : message.getContent());
        return message;
    }

    @Override
    public List<ChatMessage> getHistoryMessages(String sessionId) {
        // 修诊断报告 5：默认返回最近 50 条，避免长会话一次性加载全表导致 OOM / 响应变慢。
        // 先倒序取最近 50 条，再转正序供前端按时间线展示。
        List<ChatMessage> recent = getRecentMessages(sessionId, 50);
        // 升序排序必须加 id 作为同秒（create_time 是 DATETIME 秒精度）的 tie-breaker：
        // 否则同秒消息组内顺序会原样保留倒序查询的组内顺序，刷新后"AI 回复"被排到"客户消息"前面。
        recent.sort(Comparator.comparing(ChatMessage::getCreateTime, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(ChatMessage::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        return recent;
    }

    @Override
    public List<ChatMessage> getRecentMessages(String sessionId, int limit) {
        LambdaQueryWrapper<ChatMessage> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatMessage::getSessionId, sessionId)
                .orderByDesc(ChatMessage::getCreateTime)
                .orderByDesc(ChatMessage::getId)
                .last("LIMIT " + limit);
        return this.list(wrapper);
    }

    @Override
    public boolean deleteBySessionId(String sessionId) {
        LambdaQueryWrapper<ChatMessage> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatMessage::getSessionId, sessionId);
        return this.remove(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessage recallMessage(Long id) {
        ChatMessage message = this.getById(id);
        if (message == null) {
            throw new BusinessException("消息不存在");
        }
        if (Boolean.TRUE.equals(message.getRecalled())) {
            throw new BusinessException("消息已撤回");
        }

        message.setOriginalContent(message.getContent());
        message.setContent(RECALLED_CONTENT);
        message.setRecalled(true);
        message.setRecalledAt(LocalDateTime.now());
        this.updateById(message);
        log.info("撤回聊天消息: messageId={}, sessionId={}, senderType={}",
                id, message.getSessionId(), message.getSenderType());
        return message;
    }

    // ─────────────────────────────────────────────────────────
    // 已读回执 / 未读计数
    // ─────────────────────────────────────────────────────────

    /**
     * 阅读者角色归一化。
     *
     * <p>未读数与「标记已读」必须使用同一口径，否则会出现「角标显示有未读，
     * 点进去却没有任何一条被标记」的错位：管理员(admin)与客服(staff)看到的是同一份会话消息，
     * 因此把两者统一归到客服视角；客户固定为 customer。
     * 未知角色一并按客服视角处理，避免出现「不标记任何消息」的空转。
     */
    private String normalizeReaderRole(String readerRole) {
        if (CommonConst.SENDER_TYPE_CUSTOMER.equalsIgnoreCase(readerRole)) {
            return CommonConst.READER_ROLE_CUSTOMER;
        }
        return CommonConst.SENDER_TYPE_STAFF;
    }

    @Override
    public int markReadBySession(String sessionId, String readerRole) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        String role = normalizeReaderRole(readerRole);
        int affected = baseMapper.markSessionRead(sessionId, role);
        if (affected > 0) {
            log.info("标记消息已读: sessionId={}, readerRole={}, count={}", sessionId, role, affected);
        }
        // affected == 0 属正常情况（已全部已读 / 尚无对方消息），调用方据此跳过回执广播，避免重复推送
        return affected;
    }

    @Override
    public long countUnread(String sessionId, String readerRole) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0L;
        }
        return baseMapper.countUnread(sessionId, normalizeReaderRole(readerRole));
    }

    @Override
    public Map<String, Long> countUnreadBySessions(Collection<String> sessionIds, String readerRole) {
        Map<String, Long> result = new HashMap<>();
        if (sessionIds == null || sessionIds.isEmpty()) {
            // 空集合必须提前返回：否则 IN () 是非法 SQL，会把整个会话列表查询带崩
            return result;
        }
        List<Map<String, Object>> rows =
                baseMapper.countUnreadBySessions(sessionIds, normalizeReaderRole(readerRole));
        for (Map<String, Object> row : rows) {
            Object sid = row.get("sessionId");
            Object cnt = row.get("unread");
            if (sid == null || cnt == null) {
                continue;
            }
            result.put(String.valueOf(sid), ((Number) cnt).longValue());
        }
        return result;
    }
}
