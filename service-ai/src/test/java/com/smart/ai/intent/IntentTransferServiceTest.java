package com.smart.ai.intent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * I5 意图识别与自动转人工单元测试（零 Spring 上下文，纯 Mockito）。
 *
 * <p>覆盖：显式转人工指令立即转、咨询问句不误转、连续 2 次负面意图才转
 * （第 1 次软回复）、正常提问重置计数、空消息与 Redis 异常降级不误转。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class IntentTransferServiceTest {

    @Mock
    StringRedisTemplate redis;

    @Mock
    ValueOperations<String, String> valueOps;

    private IntentTransferService service;

    @BeforeEach
    void setUp() {
        service = new IntentTransferService(redis);
        when(redis.opsForValue()).thenReturn(valueOps);
    }

    @Test
    @DisplayName("显式转人工：命中指令立即 TRANSFER")
    void explicitTransfer() {
        assertEquals(IntentTransferService.Type.TRANSFER, service.evaluate("s1", "我要转人工").type);
        assertEquals(IntentTransferService.Type.TRANSFER, service.evaluate("s1", "请帮我接入人工").type);
    }

    @Test
    @DisplayName("咨询问句不误转：'人工客服电话是多少' 应 PROCEED")
    void consultingQuestion_notTransfer() {
        assertEquals(IntentTransferService.Type.PROCEED, service.evaluate("s1", "人工客服电话是多少").type);
    }

    @Test
    @DisplayName("连续负面意图：第1次 SOFT、第2次 TRANSFER")
    void consecutiveFrustration() {
        when(valueOps.increment("i5neg:s1")).thenReturn(1L, 2L);
        assertEquals(IntentTransferService.Type.SOFT, service.evaluate("s1", "我还是听不懂").type);
        assertEquals(IntentTransferService.Type.TRANSFER, service.evaluate("s1", "还是不明白").type);
    }

    @Test
    @DisplayName("正常提问：PROCEED 并重置负面计数")
    void normalQuestion_proceedAndReset() {
        assertEquals(IntentTransferService.Type.PROCEED, service.evaluate("s1", "如何修改手机号").type);
        verify(redis).delete("i5neg:s1");
    }

    @Test
    @DisplayName("空消息 PROCEED；Redis 异常时降级为 SOFT（不误转）")
    void blankAndRedisError() {
        assertEquals(IntentTransferService.Type.PROCEED, service.evaluate("s1", "  ").type);
        when(valueOps.increment("i5neg:s2")).thenThrow(new RuntimeException("redis down"));
        assertEquals(IntentTransferService.Type.SOFT, service.evaluate("s2", "听不懂").type);
    }
}
