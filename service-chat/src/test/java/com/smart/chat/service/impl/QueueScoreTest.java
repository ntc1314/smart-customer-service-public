package com.smart.chat.service.impl;

import com.smart.chat.entity.ChatSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * I1 排队打分单元测试（纯函数，无需 Spring 上下文）。
 *
 * <p>公式：waitSeconds × 1.0 + vipLevel × 60；VIP 等级钳制在 [0, 3]。
 */
class QueueScoreTest {

    private ChatSession session(Long customerId, LocalDateTime queuedAt, LocalDateTime createTime) {
        ChatSession s = new ChatSession();
        s.setCustomerId(customerId);
        s.setQueuedAt(queuedAt);
        s.setCreateTime(createTime);
        return s;
    }

    @Test
    @DisplayName("VIP 等级钳制：超过 3 视为 3，低于 0 视为 0")
    void vipLevel_isClampedToRange() {
        LocalDateTime now = LocalDateTime.now();
        ChatSession s = session(1L, now.minusSeconds(10), null);
        Map<Long, Integer> vip = new HashMap<>();
        vip.put(1L, 5);   // 超出上限
        assertEquals(10 + 3 * 60.0, ChatSessionServiceImpl.computeQueueScore(s, vip, now), 1e-9);

        vip.put(1L, -2);  // 低于下限
        assertEquals(10 + 0 * 60.0, ChatSessionServiceImpl.computeQueueScore(s, vip, now), 1e-9);

        vip.put(1L, 2);   // 正常范围
        assertEquals(10 + 2 * 60.0, ChatSessionServiceImpl.computeQueueScore(s, vip, now), 1e-9);
    }

    @Test
    @DisplayName("等待时长计入分数：每等待 1 秒 +1 分")
    void waitSeconds_contributesToScore() {
        LocalDateTime now = LocalDateTime.now();
        ChatSession s = session(1L, now.minusSeconds(120), null);
        Map<Long, Integer> vip = new HashMap<>();
        vip.put(1L, 0);
        assertEquals(120.0, ChatSessionServiceImpl.computeQueueScore(s, vip, now), 1e-9);
    }

    @Test
    @DisplayName("queuedAt 为 null 时回退 createTime；两者皆 null 则等待秒为 0")
    void queuedAtFallback_andNullSafe() {
        LocalDateTime now = LocalDateTime.now();
        // queuedAt 为 null → 回退 createTime
        ChatSession s1 = session(1L, null, now.minusSeconds(30));
        Map<Long, Integer> vip = new HashMap<>();
        vip.put(1L, 0);
        assertEquals(30.0, ChatSessionServiceImpl.computeQueueScore(s1, vip, now), 1e-9);

        // 两者皆 null → 等待秒为 0
        ChatSession s2 = session(1L, null, null);
        assertEquals(0.0, ChatSessionServiceImpl.computeQueueScore(s2, vip, now), 1e-9);
    }

    @Test
    @DisplayName("未命中 VIP 映射的客户按 0 级处理")
    void unknownCustomer_treatedAsVip0() {
        LocalDateTime now = LocalDateTime.now();
        ChatSession s = session(99L, now.minusSeconds(5), null);
        Map<Long, Integer> vip = new HashMap<>(); // 不含 99
        assertEquals(5.0, ChatSessionServiceImpl.computeQueueScore(s, vip, now), 1e-9);
    }
}
