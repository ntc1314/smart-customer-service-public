package com.smart.ai.emotion;

import cn.hutool.json.JSONObject;
import com.smart.ai.config.LlmRuntimeConfig;
import com.smart.ai.llm.LlmClient;
import com.smart.ai.llm.LlmResult;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * I8 客户情绪识别单元测试（零 Spring 上下文，纯 Mockito）。
 *
 * <p>覆盖：L1 词典极性打分、L0 强度符号、否定翻转、连续消极计数 + 阈值告警、
 * 60s 防抖、积极消息重置计数、L2 LLM 兜底精判、告警 payload 字段完整性。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EmotionAnalysisServiceTest {

    @Mock
    StringRedisTemplate redis;
    @Mock
    LlmClient llmClient;
    @Mock
    LlmRuntimeConfig llmRuntimeConfig;
    @Mock
    ValueOperations<String, String> ops;

    private EmotionAnalysisService service;

    @BeforeEach
    void setUp() {
        service = new EmotionAnalysisService(redis, llmClient, llmRuntimeConfig);
        when(redis.opsForValue()).thenReturn(ops);
        // 默认 L1 主路径：LLM 未启用，避免测试用例被 L2 干扰
        when(llmRuntimeConfig.isEnabled()).thenReturn(false);
        when(llmRuntimeConfig.hasApiKey()).thenReturn(false);
    }

    @Test
    @DisplayName("强消极词典 → NEGATIVE(L1)，单条不告警")
    void strongNegativeLexicon_shouldBeNegative_withoutAlert() {
        EmotionAnalysisService.EmotionDecision d = service.evaluate("s1", "你这服务太烂了，简直垃圾");
        assertEquals(EmotionAnalysisService.EmotionLabel.NEGATIVE, d.label);
        assertEquals("L1", d.source);
        assertNull(d.alertPayload, "单条消极未达阈值，不应产生告警");
    }

    @Test
    @DisplayName("连续 2 次消极 → 第 2 次产生告警 payload")
    void consecutiveNegative_reachesThreshold_alerts() {
        when(ops.increment(anyString())).thenReturn(1L, 2L);
        when(redis.hasKey(anyString())).thenReturn(false);

        EmotionAnalysisService.EmotionDecision first = service.evaluate("s2", "太烂了");
        assertNull(first.alertPayload);

        EmotionAnalysisService.EmotionDecision second = service.evaluate("s2", "垃圾服务");
        assertNotNull(second.alertPayload, "第 2 次消极应触发告警");

        JSONObject p = new JSONObject(second.alertPayload);
        assertEquals("EMOTION_ALERT", p.getStr("type"));
        assertEquals("emotion_alert", p.getStr("eventType"));
        assertEquals("s2", p.getStr("sessionId"));
        assertEquals("NEGATIVE", p.getStr("label"));
        assertEquals(2, p.getInt("negativeCount"));
        assertEquals("L1", p.getStr("source"));
        assertNotNull(p.getStr("message"));
    }

    @Test
    @DisplayName("60s 防抖：阈值内第 3 次消极不再重复告警")
    void debounce_window_suppressesRepeatedAlert() {
        when(ops.increment(anyString())).thenReturn(1L, 2L, 3L);
        // eval2 达到阈值时 hasKey 首次返回 false（未防抖，产生告警）；
        // eval3 再次消极时 hasKey 返回 true（已在防抖窗口），不再重复告警
        when(redis.hasKey(anyString())).thenReturn(false, true);

        service.evaluate("s3", "太烂了");
        EmotionAnalysisService.EmotionDecision second = service.evaluate("s3", "垃圾服务");
        assertNotNull(second.alertPayload);

        EmotionAnalysisService.EmotionDecision third = service.evaluate("s3", "差评");
        assertNull(third.alertPayload, "防抖窗口内不应重复广播告警");
    }

    @Test
    @DisplayName("积极消息 → POSITIVE 并重置连续消极计数")
    void positiveMessage_resetsCounter() {
        when(ops.increment(anyString())).thenReturn(1L);

        service.evaluate("s4", "太烂了"); // 消极 1 次
        EmotionAnalysisService.EmotionDecision positive =
                service.evaluate("s4", "谢谢你们，我很满意");
        assertEquals(EmotionAnalysisService.EmotionLabel.POSITIVE, positive.label);
        assertNull(positive.alertPayload);
        verify(redis).delete(anyString()); // 重置计数（resetCount 调用 StringRedisTemplate.delete）
    }

    @Test
    @DisplayName("否定翻转：'不垃圾' 由负转正")
    void negationFlip_turnsNegativeToPositive() {
        // "垃圾"=-3，词前含否定词"不" → 极性翻转 w = -(-3)*0.6 = +1.8 → POSITIVE
        EmotionAnalysisService.EmotionDecision d = service.evaluate("s5", "你真不垃圾，挺好的");
        assertEquals(EmotionAnalysisService.EmotionLabel.POSITIVE, d.label);
    }

    @Test
    @DisplayName("L0 强度符号：连续感叹号加权 → NEGATIVE(L0)")
    void strengthSymbol_exclaim_marksL0() {
        // "！！！" → -1.0；"慢"=-1 → score -2.0
        EmotionAnalysisService.EmotionDecision d = service.evaluate("s6", "太慢了！！！");
        assertEquals(EmotionAnalysisService.EmotionLabel.NEGATIVE, d.label);
        assertEquals("L0", d.source);
    }

    @Test
    @DisplayName("空白消息 → NEUTRAL，不产生告警")
    void blankMessage_isNeutral_noAlert() {
        EmotionAnalysisService.EmotionDecision d = service.evaluate("s7", "   ");
        assertEquals(EmotionAnalysisService.EmotionLabel.NEUTRAL, d.label);
        assertNull(d.alertPayload);
    }

    @Test
    @DisplayName("L2 LLM 兜底：歧义带 + 情绪词 + 已配密钥 → 精判 NEGATIVE(L2)")
    void l2Fallback_refinesAmbiguousToNegative() {
        when(llmRuntimeConfig.isEnabled()).thenReturn(true);
        when(llmRuntimeConfig.hasApiKey()).thenReturn(true);
        when(llmClient.emoAnalyze(anyString())).thenReturn(LlmResult.ok("消极 0.92", 100));

        EmotionAnalysisService.EmotionDecision d =
                service.evaluate("s8", "感觉有点糟糕，不太行啊");
        assertEquals(EmotionAnalysisService.EmotionLabel.NEGATIVE, d.label);
        assertEquals("L2", d.source);
        verify(llmClient).emoAnalyze(anyString());
    }
}
