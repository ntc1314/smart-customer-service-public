package com.smart.chat.service;

import com.smart.chat.feign.StaffFeignClient;
import com.smart.common.vo.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * I6 客服会话计数同步（Redis 重试队列 + SETNX 分布式锁）单元测试（纯 Mockito）。
 *
 * <p>覆盖：成功不入队、失败/异常入队且方向前缀正确、重试次数累加、
 * 未抢到锁不消费、消费成功移出队列、超过重试上限丢弃、队列大小 null 安全。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StaffCountSyncServiceTest {

    private static final String QUEUE = "scs:staff:count:retry";

    @Mock
    StaffFeignClient staffFeignClient;

    @Mock
    StringRedisTemplate redis;

    @Mock
    HashOperations<String, Object, Object> hashOps;

    @Mock
    ValueOperations<String, String> valueOps;

    @InjectMocks
    StaffCountSyncService service;

    @BeforeEach
    void setUp() {
        when(redis.opsForHash()).thenReturn(hashOps);
        when(redis.opsForValue()).thenReturn(valueOps);
    }

    @Test
    @DisplayName("计数+1：Feign 成功不进重试队列")
    void increment_success_noRetry() {
        when(staffFeignClient.incrementSessionCount(1L)).thenReturn(Result.success());
        service.incrementWithRetry(1L);
        verify(hashOps, never()).put(anyString(), any(), any());
    }

    @Test
    @DisplayName("计数+1：Feign 返回失败码 → 入队 inc:1")
    void increment_failure_enqueues() {
        when(staffFeignClient.incrementSessionCount(2L)).thenReturn(Result.error("staff down"));
        when(hashOps.get(QUEUE, "2")).thenReturn(null);
        service.incrementWithRetry(2L);
        verify(hashOps).put(QUEUE, "2", "inc:1");
    }

    @Test
    @DisplayName("计数+1：Feign 抛异常 → 入队 inc:1")
    void increment_exception_enqueues() {
        when(staffFeignClient.incrementSessionCount(3L)).thenThrow(new RuntimeException("timeout"));
        when(hashOps.get(QUEUE, "3")).thenReturn(null);
        service.incrementWithRetry(3L);
        verify(hashOps).put(QUEUE, "3", "inc:1");
    }

    @Test
    @DisplayName("计数-1：Feign 返回 null → 入队 dec:1")
    void decrement_failure_enqueuesDec() {
        when(staffFeignClient.decrementSessionCount(4L)).thenReturn(null);
        when(hashOps.get(QUEUE, "4")).thenReturn(null);
        service.decrementWithRetry(4L);
        verify(hashOps).put(QUEUE, "4", "dec:1");
    }

    @Test
    @DisplayName("重试次数累加：已有 inc:2 → 入队 inc:3")
    void enqueue_accumulatesRetryCount() {
        when(staffFeignClient.incrementSessionCount(5L)).thenReturn(Result.error("x"));
        when(hashOps.get(QUEUE, "5")).thenReturn("inc:2");
        service.incrementWithRetry(5L);
        verify(hashOps).put(QUEUE, "5", "inc:3");
    }

    @Test
    @DisplayName("定时消费：未抢到分布式锁则不处理")
    void processRetryQueue_lockNotAcquired() {
        when(valueOps.setIfAbsent(eq("scs:staff:count:retry:lock"), eq("1"), eq(30L), any()))
                .thenReturn(false);
        service.processRetryQueue();
        verify(hashOps, never()).entries(anyString());
    }

    @Test
    @DisplayName("定时消费：重试成功 → 移出队列")
    void processRetryQueue_success_removes() {
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        Map<Object, Object> entries = new HashMap<>();
        entries.put("7", "inc:1");
        when(hashOps.entries(QUEUE)).thenReturn(entries);
        when(staffFeignClient.incrementSessionCount(7L)).thenReturn(Result.success());
        service.processRetryQueue();
        verify(hashOps).delete(QUEUE, "7");
    }

    @Test
    @DisplayName("定时消费：重试次数超上限 → 直接丢弃，不再调用 Feign")
    void processRetryQueue_exceedMax_drops() {
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        Map<Object, Object> entries = new HashMap<>();
        entries.put("8", "inc:99");
        when(hashOps.entries(QUEUE)).thenReturn(entries);
        service.processRetryQueue();
        verify(hashOps).delete(QUEUE, "8");
        verify(staffFeignClient, never()).incrementSessionCount(8L);
    }

    @Test
    @DisplayName("队列大小：Hash size 为 null 时返回 0")
    void queueSize_nullSafe() {
        when(hashOps.size(QUEUE)).thenReturn(null);
        assertEquals(0, service.getRetryQueueSize());
        when(hashOps.size(QUEUE)).thenReturn(3L);
        assertEquals(3, service.getRetryQueueSize());
    }
}
