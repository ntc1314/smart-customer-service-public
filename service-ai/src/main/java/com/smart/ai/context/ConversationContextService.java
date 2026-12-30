package com.smart.ai.context;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * 多轮对话上下文服务（创新 I4）。
 *
 * <p>把每个会话最近的若干轮对话存入 Redis，调用大模型前取回拼进 Prompt，
 * 让模型能理解用户的指代（如"它""这个""那款"），实现多轮连贯作答。
 *
 * <p>设计要点：
 * <ul>
 *   <li>Redis key = {@code ctx:{sessionId}}，值为 List（每个元素是一条消息，角色前缀区分用户/客服）。</li>
 *   <li>滑动窗口：只保留最近 {@link #MAX_TURNS} 轮（即 2×MAX_TURNS 条消息），超出部分 {@code trim} 丢弃，
 *       避免上下文无限膨胀推高 token 成本与延迟。</li>
 *   <li>TTL = {@link #TTL_SECONDS}（30 分钟）：会话长时间无活动后上下文自动过期，不残留脏数据。</li>
 *   <li>无 Redis 时整体降级为"无上下文"（返回空串、不抛异常），不影响主问答链路。</li>
 * </ul>
 */
@Slf4j
@Service
public class ConversationContextService {

    private final StringRedisTemplate stringRedisTemplate;

    /** Redis key 前缀 */
    private static final String KEY_PREFIX = "ctx:";
    /** 保留最近轮数 */
    private static final int MAX_TURNS = 5;
    /** 上下文过期时间（秒）= 30 分钟 */
    private static final long TTL_SECONDS = 30 * 60;

    public ConversationContextService(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 记录一轮对话（用户提问 + 客服回答）。
     *
     * @param sessionId    会话 ID
     * @param userMessage  用户本轮提问
     * @param assistantMessage 客服本轮回答
     */
    public void recordTurn(String sessionId, String userMessage, String assistantMessage) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            String key = KEY_PREFIX + sessionId;
            stringRedisTemplate.opsForList().rightPush(key, "用户：" + (userMessage == null ? "" : userMessage));
            stringRedisTemplate.opsForList().rightPush(key, "客服：" + (assistantMessage == null ? "" : assistantMessage));
            // 仅保留最近 MAX_TURNS 轮 = 2×MAX_TURNS 条消息
            stringRedisTemplate.opsForList().trim(key, -2L * MAX_TURNS, -1L);
            stringRedisTemplate.expire(key, Duration.ofSeconds(TTL_SECONDS));
        } catch (Exception e) {
            // 上下文是增强项，任何异常都不应阻断主问答
            log.warn("记录对话上下文失败，跳过。sessionId={}, cause={}", sessionId, e.getMessage());
        }
    }

    /**
     * 取回最近若干轮对话历史，格式化为可直接拼进 Prompt 的文本。
     * 无上下文或 Redis 不可用时返回空串。
     */
    public String getHistory(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return "";
        }
        try {
            String key = KEY_PREFIX + sessionId;
            List<String> list = stringRedisTemplate.opsForList().range(key, -2L * MAX_TURNS, -1L);
            if (list == null || list.isEmpty()) {
                return "";
            }
            return String.join("\n", list);
        } catch (Exception e) {
            log.warn("读取对话上下文失败，返回空。sessionId={}, cause={}", sessionId, e.getMessage());
            return "";
        }
    }

    /**
     * 清除某会话的上下文（如会话关闭时调用，避免脏数据残留）。
     */
    public void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            stringRedisTemplate.delete(KEY_PREFIX + sessionId);
        } catch (Exception e) {
            log.warn("清除对话上下文失败，跳过。sessionId={}, cause={}", sessionId, e.getMessage());
        }
    }
}
