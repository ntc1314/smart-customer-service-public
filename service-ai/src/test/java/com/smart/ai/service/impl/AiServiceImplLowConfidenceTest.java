package com.smart.ai.service.impl;

import com.smart.ai.config.LlmProperties;
import com.smart.ai.config.LlmRuntimeConfig;
import com.smart.ai.context.ConversationContextService;
import com.smart.ai.emotion.EmotionAnalysisService;
import com.smart.ai.entity.KnowledgeBase;
import com.smart.ai.feign.ChatFeignClient;
import com.smart.ai.feign.StaffFeignClient;
import com.smart.ai.intent.IntentTransferService;
import com.smart.ai.llm.LlmClient;
import com.smart.ai.llm.LlmResult;
import com.smart.ai.retrieval.KnowledgeIndexService;
import com.smart.ai.retrieval.ScoredKnowledge;
import com.smart.ai.service.IntentRecordService;
import com.smart.ai.service.KnowledgeBaseService;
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

import java.lang.reflect.Constructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * I5 低置信度自动转人工分支单元测试（零 Spring 上下文，纯 Mockito）。
 *
 * <p>目标：填补 Jacoco 中 {@code AiServiceImpl}（尤其 {@code :386}
 * {@code if (confidence < LOW_CONFIDENCE_THRESHOLD)}）的覆盖率缺口。
 *
 * <p>覆盖两条分支：
 * <ul>
 *   <li>低置信度（检索得分 &lt; 0.3）：不作答，自动转人工（isTransferredToHuman=true，source=HYBRID）。</li>
 *   <li>正常置信度（检索得分 ≥ 0.3）：采用知识库条目原文作答（isTransferredToHuman=false）。</li>
 * </ul>
 *
 * <p>走通主链路：processMessage → (I8 情绪无告警) → (I5 正常继续) → hybridRetrieve
 * （索引就绪 / 无关键词强命中 / 召回非空 / Rerank 降级 / LLM 生成失败）→ 到达低置信判断。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiServiceImplLowConfidenceTest {

    @Mock
    private KnowledgeBaseService knowledgeBaseService;
    @Mock
    private IntentRecordService intentRecordService;
    @Mock
    private LlmClient llmClient;
    @Mock
    private StaffFeignClient staffFeignClient;
    @Mock
    private ChatFeignClient chatFeignClient;
    @Mock
    private LlmRuntimeConfig llmRuntimeConfig;
    @Mock
    private KnowledgeIndexService knowledgeIndexService;
    @Mock
    private LlmProperties llmProperties;
    @Mock
    private ConversationContextService conversationContextService;
    @Mock
    private IntentTransferService intentTransferService;
    @Mock
    private EmotionAnalysisService emotionAnalysisService;

    @InjectMocks
    private AiServiceImpl aiService;

    /** 检索命中的知识条目（mock，按需 stub getAnswer/getCategory）。 */
    private KnowledgeBase kb;

    @BeforeEach
    void setUp() {
        kb = mock(KnowledgeBase.class);

        // 公共桩：情绪识别无告警（alertPayload=null，不触发 WS 广播）。
        // EmotionDecision 是 final 类，Mockito 无法 mock，故用反射构造一个 alertPayload=null 的实例。
        when(emotionAnalysisService.evaluate(anyString(), anyString())).thenReturn(noAlertDecision());

        // I5 意图识别：返回 PROCEED 决策（final 类，无法 mock，用反射构造）。
        // type=PROCEED → 既非 TRANSFER 也非 SOFT → 继续走检索链路。
        when(intentTransferService.evaluate(anyString(), anyString())).thenReturn(proceedDecision());

        // 多轮上下文：无历史（避免 I4 召回为空时的 LLM 兜底分支）
        when(conversationContextService.getHistory(anyString())).thenReturn(null);

        // 知识库非空（否则 processMessage 提前返回"知识库为空"）
        when(knowledgeBaseService.searchForMatch(anyString())).thenReturn(List.of(kb));

        // 混合检索通道开启
        when(llmProperties.isHybridMode()).thenReturn(true);
        when(llmProperties.getRecallThreshold()).thenReturn(0.3);
        when(llmProperties.getRecallTopN()).thenReturn(5);

        // 索引就绪
        when(knowledgeIndexService.isReady()).thenReturn(true);

        // Rerank 不可用 → 退回 TF-IDF 首名，confidence 取召回得分
        when(llmClient.rerank(anyString(), anyList()))
                .thenReturn(LlmResult.fail(LlmResult.Status.NOT_CONFIGURED, 0L, "rerank disabled"));

        // LLM 生成失败 → 落到 :381 之后的低置信/原文分支
        when(llmClient.answer(anyString(), anyList(), any()))
                .thenReturn(LlmResult.fail(LlmResult.Status.NOT_CONFIGURED, 0L, "llm disabled"));

        // buildResult 需要的运行期配置
        when(llmRuntimeConfig.getModel()).thenReturn("test-model");
        when(llmRuntimeConfig.getBaseUrl()).thenReturn("https://api.openai.com/v1");

        // checkAndPrepareTransfer：会话状态查询返回 null（跳过 closed 判断）；无可用客服 → 仍返回转人工提示
        when(chatFeignClient.getSession(anyString())).thenReturn(null);
        Result<List<Map<String, Object>>> noStaff = new Result<>(200, "ok", Collections.emptyList());
        when(staffFeignClient.getAvailableStaff(any())).thenReturn(noStaff);
    }

    @Test
    @DisplayName("I5 低置信度(<0.3)：检索得分过低自动转人工")
    void lowConfidence_shouldAutoTransferToHuman() {
        // 召回候选得分 0.2 < LOW_CONFIDENCE_THRESHOLD(0.3)
        when(knowledgeIndexService.recall(anyString(), anyInt(), anyDouble()))
                .thenReturn(List.of(new ScoredKnowledge(kb, 0.2d)));

        Map<String, Object> result = aiService.processMessage("session-1", "我的订单什么时候发货");

        assertNotNull(result, "低置信度应返回结果而非 null");
        assertEquals("HYBRID", result.get("source"), "低置信转人工走 I3 混合检索混合通道");
        assertEquals("unknown", result.get("intent"), "无法作答，意图标记 unknown");
        assertTrue((Boolean) result.get("isTransferredToHuman"), "得分<0.3 必须自动转人工");
        // buildAndRecord 对 confidence 做 setScale(4) → 0.2000
        assertEquals(BigDecimal.valueOf(0.2).setScale(4, RoundingMode.HALF_UP), result.get("confidence"));
        assertNotNull(result.get("answer"));
        assertFalse(((String) result.get("answer")).isEmpty(), "转人工应给出来自 checkAndPrepareTransfer 的回复");

        // 验证确实走过了 checkAndPrepareTransfer（查可用客服）
        verify(staffFeignClient).getAvailableStaff(any());
    }

    @Test
    @DisplayName("正常置信度(≥0.3)：采用知识库条目原文作答，不转人工")
    void normalConfidence_shouldAnswerFromKnowledge() {
        // 召回候选得分 0.7 ≥ LOW_CONFIDENCE_THRESHOLD(0.3)
        when(knowledgeIndexService.recall(anyString(), anyInt(), anyDouble()))
                .thenReturn(List.of(new ScoredKnowledge(kb, 0.7d)));
        when(kb.getAnswer()).thenReturn("这是订单发货时间说明");
        when(kb.getCategory()).thenReturn("shipping");

        Map<String, Object> result = aiService.processMessage("session-2", "我的订单什么时候发货");

        assertNotNull(result, "正常置信度应返回结果而非 null");
        assertEquals("HYBRID", result.get("source"));
        assertFalse((Boolean) result.get("isTransferredToHuman"), "得分≥0.3 不应转人工，应直接作答");
        assertEquals(BigDecimal.valueOf(0.7).setScale(4, RoundingMode.HALF_UP), result.get("confidence"));
        assertEquals("这是订单发货时间说明", result.get("answer"), "应直接采用知识库条目原文");
    }

    /**
     * 反射构造一个 alertPayload=null 的 EmotionDecision（final 类，Mockito 无法 mock）。
     * 这样 emotionAnalysisService.evaluate 返回的决策不会触发 WS 告警广播，主链路得以继续。
     */
    private static EmotionAnalysisService.EmotionDecision noAlertDecision() {
        try {
            Constructor<EmotionAnalysisService.EmotionDecision> ctor =
                    EmotionAnalysisService.EmotionDecision.class.getDeclaredConstructor(
                            EmotionAnalysisService.EmotionLabel.class, double.class, String.class, String.class);
            ctor.setAccessible(true);
            return ctor.newInstance(EmotionAnalysisService.EmotionLabel.NEUTRAL, 0.0, "L1", null);
        } catch (Exception e) {
            throw new RuntimeException("无法构造 no-alert EmotionDecision", e);
        }
    }

    /**
     * 反射构造一个 type=PROCEED 的 IntentTransferService.Decision（final 类，Mockito 无法 mock）。
     * 让 I5 意图识别不触发转人工，主链路继续走混合检索。
     */
    private static IntentTransferService.Decision proceedDecision() {
        try {
            Constructor<IntentTransferService.Decision> ctor =
                    IntentTransferService.Decision.class.getDeclaredConstructor(
                            IntentTransferService.Type.class, String.class);
            ctor.setAccessible(true);
            return ctor.newInstance(IntentTransferService.Type.PROCEED, null);
        } catch (Exception e) {
            throw new RuntimeException("无法构造 PROCEED Decision", e);
        }
    }
}
