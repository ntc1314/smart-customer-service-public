package com.smart.ai.context;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * I4 多轮对话上下文单元测试（零 Spring 上下文，纯 Mockito）。
 *
 * <p>覆盖：写入两条并裁剪为最近 10 条 + 30 分钟 TTL、按换行拼接历史、
 * 空会话/空列表/Redis 异常一律降级返回空串、clear 删除 key。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConversationContextServiceTest {

    @Mock
    StringRedisTemplate redis;

    @Mock
    ListOperations<String, String> listOps;

    private ConversationContextService service;

    @BeforeEach
    void setUp() {
        service = new ConversationContextService(redis);
        when(redis.opsForList()).thenReturn(listOps);
    }

    @Test
    @DisplayName("recordTurn：写用户/客服两条、裁剪最近10条、设30分钟 TTL")
    void recordTurn_pushesTwoAndTrims() {
        service.recordTurn("s1", "忘记密码了", "请点击找回密码");
        verify(listOps).rightPush("ctx:s1", "用户：忘记密码了");
        verify(listOps).rightPush("ctx:s1", "客服：请点击找回密码");
        verify(listOps).trim("ctx:s1", -10L, -1L);
        verify(redis).expire(eq("ctx:s1"), eq(Duration.ofSeconds(1800)));
    }

    @Test
    @DisplayName("recordTurn：sessionId 为空直接跳过，不访问 Redis")
    void recordTurn_blankSessionId_noop() {
        service.recordTurn("", "a", "b");
        service.recordTurn(null, "a", "b");
        verifyNoInteractions(listOps);
    }

    @Test
    @DisplayName("getHistory：换行拼接历史；空列表/null 返回空串")
    void getHistory_joinsOrEmpty() {
        when(listOps.range("ctx:s1", -10L, -1L)).thenReturn(List.of("用户：a", "客服：b"));
        assertEquals("用户：a\n客服：b", service.getHistory("s1"));

        when(listOps.range("ctx:s2", -10L, -1L)).thenReturn(List.of());
        assertEquals("", service.getHistory("s2"));

        when(listOps.range("ctx:s3", -10L, -1L)).thenReturn(null);
        assertEquals("", service.getHistory("s3"));

        assertTrue(service.getHistory("").isEmpty());
        assertTrue(service.getHistory(null).isEmpty());
    }

    @Test
    @DisplayName("getHistory：Redis 异常时降级返回空串，不抛出")
    void getHistory_redisError_returnsEmpty() {
        when(listOps.range("ctx:boom", -10L, -1L)).thenThrow(new RuntimeException("redis down"));
        assertEquals("", service.getHistory("boom"));
    }

    @Test
    @DisplayName("clear：删除会话 key；空 sessionId 不操作")
    void clear_deletesKey() {
        service.clear("s1");
        verify(redis).delete("ctx:s1");
        service.clear("");
        verify(redis, never()).delete("");
    }
}
