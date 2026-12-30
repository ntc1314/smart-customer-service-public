package com.smart.ai.intent;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * 客户意图识别与自动转人工（创新 I5）。
 *
 * <p>当自助客服多次无法解决用户问题时，主动把对话转给人工，而不是让用户反复碰壁。
 * 触发规则（与进度清单 Day 10-11 一致）：
 * <ul>
 *   <li><b>显式转人工</b>：用户消息命中"转人工 / 人工客服 / 找人工"等词 → 立即转人工（最高优先）。</li>
 *   <li><b>连续负面意图</b>：用户连续 {@link #THRESHOLD} 次表达"听不懂 / 不明白"等挫败感 → 自动转人工。</li>
 *   <li><b>正常提问</b>：未命中上述两类 → 重置负面计数，正常走检索链路。</li>
 * </ul>
 *
 * <p>负面计数存 Redis（key {@code i5neg:{sessionId}}，TTL 30 分钟），会话无活动后自动过期。
 * 无 Redis 时降级为"仅显式转人工生效、忽略连续负面计数"（不影响主链路）。
 */
@Slf4j
@Service
public class IntentTransferService {

    private final StringRedisTemplate stringRedisTemplate;

    private static final String KEY_PREFIX = "i5neg:";
    private static final long TTL_SECONDS = 30 * 60;
    /** 连续负面意图达到此次数即自动转人工 */
    private static final int THRESHOLD = 2;

    /**
     * 显式转人工：用户直接下达"转接人工"指令才触发。
     * 注意：只匹配转接动作，不匹配"怎么联系人工客服 / 人工客服电话多少"这类咨询问句
     * （那是合法的知识库问题，应由 KB 条目 8 回答，不能误转）。
     */
    private static final Pattern EXPLICIT_TRANSFER = Pattern.compile(
            "转人工|转接人工|接入人工|找人工|我要人工|叫人工|有人工吗|人工在吗|连接人工");
    /** 负面/挫败意图：用户表达听不懂、不满意 */
    private static final Pattern FRUSTRATED = Pattern.compile(
            "听不懂|听不明白|不明白|不懂|搞不懂|搞不明白|还是不行|没用|没听懂|不理解|越说越乱|说不清楚|答非所问|解决不了");

    public IntentTransferService(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /** 转人工决策类型 */
    public enum Type {
        /** 正常走检索链路 */
        PROCEED,
        /** 安抚式软回复（不计为转人工，但已累计一次负面） */
        SOFT,
        /** 自动转人工 */
        TRANSFER
    }

    /** 决策结果：调用方据此决定下一步动作 */
    public static final class Decision {
        public final Type type;
        public final String reason;
        private Decision(Type type, String reason) {
            this.type = type;
            this.reason = reason;
        }
        static Decision proceed() {
            return new Decision(Type.PROCEED, null);
        }
        static Decision soft(String reason) {
            return new Decision(Type.SOFT, reason);
        }
        static Decision transfer(String reason) {
            return new Decision(Type.TRANSFER, reason);
        }
    }

    /**
     * 评估用户消息的转人工意图。
     *
     * @param sessionId 会话 ID（用于跨轮计数）
     * @param message   用户本轮消息
     * @return 决策；调用方据此转人工 / 软回复 / 继续检索
     */
    public Decision evaluate(String sessionId, String message) {
        if (message == null || message.isBlank()) {
            return Decision.proceed();
        }
        // 1) 显式转人工：立即转，不受计数限制
        if (EXPLICIT_TRANSFER.matcher(message).find()) {
            log.info("I5 命中显式转人工意图，立即转人工。sessionId={}", sessionId);
            reset(sessionId);
            return Decision.transfer("I5 显式转人工意图");
        }
        // 2) 连续负面意图
        if (FRUSTRATED.matcher(message).find()) {
            int n = incr(sessionId);
            log.info("I5 命中负面意图，当前连续次数={}，阈值={}。sessionId={}", n, THRESHOLD, sessionId);
            if (n >= THRESHOLD) {
                reset(sessionId);
                return Decision.transfer("I5 连续" + THRESHOLD + "次负面意图自动转人工");
            }
            return Decision.soft("I5 第" + n + "次负面意图，未达阈值，安抚软回复");
        }
        // 3) 正常提问：重置负面计数
        reset(sessionId);
        return Decision.proceed();
    }

    /** 负面计数 +1，返回加后的值；Redis 不可用时返回 1（单次不触发，仅显式转人工生效） */
    private int incr(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return 1;
        }
        try {
            String key = KEY_PREFIX + sessionId;
            Long n = stringRedisTemplate.opsForValue().increment(key);
            stringRedisTemplate.expire(key, Duration.ofSeconds(TTL_SECONDS));
            return n == null ? 1 : n.intValue();
        } catch (Exception e) {
            log.warn("I5 负面计数自增失败，降级返回 1。sessionId={}, cause={}", sessionId, e.getMessage());
            return 1;
        }
    }

    private void reset(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            stringRedisTemplate.delete(KEY_PREFIX + sessionId);
        } catch (Exception e) {
            log.warn("I5 负面计数重置失败，跳过。sessionId={}, cause={}", sessionId, e.getMessage());
        }
    }
}
