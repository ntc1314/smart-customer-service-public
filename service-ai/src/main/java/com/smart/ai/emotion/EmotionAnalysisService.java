package com.smart.ai.emotion;

import cn.hutool.json.JSONObject;
import com.smart.ai.config.LlmRuntimeConfig;
import com.smart.ai.llm.LlmClient;
import com.smart.ai.llm.LlmResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 客户情绪识别（创新 I8，Day 14）。
 *
 * <p>设计原则：<b>以零 LLM 的本地词典为主路径</b>，LLM 仅作兜底，把 API 成本压到最低。
 * 四层漏斗（本实现落地 L0/L1/L2，L3 本地分类器为可选扩展位）：
 * <ul>
 *   <li><b>L0 强度符号</b>：连续感叹号「！！！」/问号「？？？」直接加权消极（表达激动/质问）。</li>
 *   <li><b>L1 情感词典（主路径，零 LLM）</b>：极性词加权 + 程度副词倍率 + 否定翻转，得到 {@code score}；
 *        {@code score <= -1} 判消极，{@code >= 1} 判积极，之间为中性歧义带。</li>
 *   <li><b>L2 LLM 精判（兜底）</b>：仅当落在「歧义带」且消息含情绪相关词 / 假阳性易混词（退款/投诉等）
 *        ，且 LLM 已配置时，才调用 {@link LlmClient#emoAnalyze(String)} 精判或消解误判。
 *        占比通常 5%~15%，绝大多数消息走 L1 完全不调模型。</li>
 *   <li><b>L3 本地分类器（可选）</b>：后续可替换为轻量本地模型，本版留作扩展位。</li>
 * </ul>
 *
 * <p><b>告警策略（与 I5 意图转人工解耦）</b>：I8 只做「风险预警」，不触发转人工。
 * 连续 {@link #NEGATIVE_THRESHOLD} 次消极消息 → 向在线客服广播 {@code EMOTION_ALERT}（经 WS）；
 * 同一会话 60 秒内只广播一次（{@code i8alert:{sessionId}} 防抖），避免刷屏打扰客服。
 * 连续消极计数存 Redis（{@code i8emo:{sessionId}}，TTL 30 分钟），正常/积极消息自动重置。
 */
@Slf4j
@Service
public class EmotionAnalysisService {

    private final StringRedisTemplate stringRedisTemplate;
    private final LlmClient llmClient;
    private final LlmRuntimeConfig llmRuntimeConfig;

    private static final String KEY_PREFIX = "i8emo:";
    private static final String ALERT_PREFIX = "i8alert:";
    private static final long TTL_SECONDS = 30 * 60;
    /** 同一会话告警广播防抖窗口：60 秒内不重复广播 */
    private static final long ALERT_DEBOUNCE_SECONDS = 60;
    /** 连续消极达到此次数才向客服告警（单句误判不打扰客服） */
    private static final int NEGATIVE_THRESHOLD = 2;
    /** 词典分值绝对值低于此值视为歧义，可能交由 L2 精判 */
    private static final double AMBIGUOUS_BAND = 1.0;

    // ===== L1 情感词典：极性词 → 权重（负权重越多越消极） =====
    private static final Map<String, Integer> NEGATIVE_LEXICON = new HashMap<>();
    private static final Map<String, Integer> POSITIVE_LEXICON = new HashMap<>();
    static {
        // 愤怒 / 强烈不满（强特征，命中即拉低 score）
        NEGATIVE_LEXICON.put("气死", -3); NEGATIVE_LEXICON.put("太烂", -3); NEGATIVE_LEXICON.put("垃圾", -3);
        NEGATIVE_LEXICON.put("骗", -2); NEGATIVE_LEXICON.put("欺骗", -3); NEGATIVE_LEXICON.put("敷衍", -2);
        NEGATIVE_LEXICON.put("糊弄", -2); NEGATIVE_LEXICON.put("解决不了", -2); NEGATIVE_LEXICON.put("答非所问", -2);
        NEGATIVE_LEXICON.put("没用", -2); NEGATIVE_LEXICON.put("差劲", -2); NEGATIVE_LEXICON.put("失望", -2);
        NEGATIVE_LEXICON.put("无语", -2); NEGATIVE_LEXICON.put("郁闷", -2); NEGATIVE_LEXICON.put("烦躁", -2);
        NEGATIVE_LEXICON.put("讨厌", -2); NEGATIVE_LEXICON.put("坑人", -2); NEGATIVE_LEXICON.put("退钱", -2);
        NEGATIVE_LEXICON.put("差评", -2); NEGATIVE_LEXICON.put("生气", -2); NEGATIVE_LEXICON.put("火大", -2);
        NEGATIVE_LEXICON.put("受够了", -3); NEGATIVE_LEXICON.put("无法接受", -2); NEGATIVE_LEXICON.put("要投诉", -3);
        NEGATIVE_LEXICON.put("什么破", -3); NEGATIVE_LEXICON.put("投诉", -2); NEGATIVE_LEXICON.put("退款", -2);
        // 轻度消极
        NEGATIVE_LEXICON.put("烦", -1); NEGATIVE_LEXICON.put("慢", -1); NEGATIVE_LEXICON.put("催", -1);
        NEGATIVE_LEXICON.put("等了", -1); NEGATIVE_LEXICON.put("半天", -1); NEGATIVE_LEXICON.put("不行", -1);
        NEGATIVE_LEXICON.put("还是不行", -2); NEGATIVE_LEXICON.put("搞不定", -2);
        // 正面
        POSITIVE_LEXICON.put("谢谢", 1); POSITIVE_LEXICON.put("感谢", 1); POSITIVE_LEXICON.put("满意", 2);
        POSITIVE_LEXICON.put("很好", 2); POSITIVE_LEXICON.put("不错", 2); POSITIVE_LEXICON.put("棒", 2);
        POSITIVE_LEXICON.put("赞", 2); POSITIVE_LEXICON.put("开心", 2); POSITIVE_LEXICON.put("喜欢", 1);
        POSITIVE_LEXICON.put("解决了", 2); POSITIVE_LEXICON.put("可以", 1); POSITIVE_LEXICON.put("好的", 1);
        POSITIVE_LEXICON.put("太好了", 2); POSITIVE_LEXICON.put("厉害", 1); POSITIVE_LEXICON.put("清楚", 1);
    }

    // 程度副词 → 倍率
    private static final Map<String, Double> DEGREE_ADVERB = new HashMap<>();
    static {
        DEGREE_ADVERB.put("非常", 1.6); DEGREE_ADVERB.put("特别", 1.6); DEGREE_ADVERB.put("十分", 1.5);
        DEGREE_ADVERB.put("极其", 1.8); DEGREE_ADVERB.put("极度", 1.8); DEGREE_ADVERB.put("太", 1.5);
        DEGREE_ADVERB.put("很", 1.4); DEGREE_ADVERB.put("真的", 1.3); DEGREE_ADVERB.put("实在", 1.3);
        DEGREE_ADVERB.put("有点", 1.2); DEGREE_ADVERB.put("有些", 1.2); DEGREE_ADVERB.put("挺", 1.2);
        DEGREE_ADVERB.put("超级", 1.8); DEGREE_ADVERB.put("巨", 1.8); DEGREE_ADVERB.put("最", 1.6);
    }

    // 否定词（翻转极性：如"不满意"=消极，"不烦"=中性偏正）
    private static final Set<String> NEGATION = new HashSet<>(Arrays.asList(
            "不", "没", "没有", "无", "别", "未", "甭", "莫", "非", "不太", "不是", "并不"));

    // L0 强度符号
    private static final Pattern MULTI_EXCLAIM = Pattern.compile("!{2,}|！{2,}");
    private static final Pattern MULTI_QUESTION = Pattern.compile("\\?{2,}|？{2,}");

    // 歧义触发词：命中且词典判不出极性时才上 LLM（控制成本）
    private static final Pattern AMBIGUOUS_TRIGGER = Pattern.compile(
            "烦|糟糕|讨厌|失望|郁闷|无奈|暴躁|焦虑|还行|还可以|一般|勉强|凑合|无所谓|随便|行吧|" +
            "不太|不是很|有点|感觉|好像|是不是|能不能|希望|期待|担心|怕|不开心|不高兴");

    // 假阳性易混词：多为业务咨询（退款流程/投诉渠道），本身不表达情绪，需 LLM 消解
    private static final Pattern FALSE_POSITIVE_PRONE = Pattern.compile(
            "退款|投诉|差评|赔偿|维权|举报|退货");

    public enum EmotionLabel { POSITIVE, NEUTRAL, NEGATIVE }

    /** 决策结果：调用方据此决定是否广播告警（alertPayload 非空即广播，但不触发转人工） */
    public static final class EmotionDecision {
        public final EmotionLabel label;
        public final double score;
        public final String source;       // L0 / L1 / L2
        public final String alertPayload; // 非空表示需向客服广播告警（JSON 串）
        private EmotionDecision(EmotionLabel label, double score, String source, String alertPayload) {
            this.label = label; this.score = score; this.source = source; this.alertPayload = alertPayload;
        }
        static EmotionDecision of(EmotionLabel label, double score, String source) {
            return new EmotionDecision(label, score, source, null);
        }
        static EmotionDecision alert(EmotionLabel label, double score, String source, String payload) {
            return new EmotionDecision(label, score, source, payload);
        }
    }

    public EmotionAnalysisService(StringRedisTemplate stringRedisTemplate, LlmClient llmClient,
                                   LlmRuntimeConfig llmRuntimeConfig) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.llmClient = llmClient;
        this.llmRuntimeConfig = llmRuntimeConfig;
    }

    /**
     * 评估一轮用户消息的情绪，并完成连续消极计数与告警决策。
     *
     * @param sessionId 会话 ID（跨轮计数维度）
     * @param message   用户本轮消息
     * @return 决策；alertPayload 非空表示应广播给客服（调用方负责经 Feign 推 WS）
     */
    public EmotionDecision evaluate(String sessionId, String message) {
        if (message == null || message.isBlank()) {
            return EmotionDecision.of(EmotionLabel.NEUTRAL, 0.0, "L1");
        }
        String m = message.trim();

        // ===== L0 强度符号：连续感叹/问号表达激动、质问 =====
        double score = 0.0;
        boolean l0 = false;
        boolean exclaim = MULTI_EXCLAIM.matcher(m).find();
        boolean question = MULTI_QUESTION.matcher(m).find();
        if (exclaim) { score -= 1.0; l0 = true; }
        if (question) { score -= 0.5; l0 = true; }

        // ===== L1 情感词典极性打分（主路径，零 LLM） =====
        for (Map.Entry<String, Integer> e : NEGATIVE_LEXICON.entrySet()) {
            int idx = m.indexOf(e.getKey());
            while (idx >= 0) {
                double w = e.getValue();
                if (precededByNegation(m, idx)) w = -w * 0.6;   // 否定翻转
                w *= degreeMultiplierBefore(m, idx);           // 程度副词倍率
                score += w;
                idx = m.indexOf(e.getKey(), idx + e.getKey().length());
            }
        }
        for (Map.Entry<String, Integer> e : POSITIVE_LEXICON.entrySet()) {
            int idx = m.indexOf(e.getKey());
            while (idx >= 0) {
                double w = e.getValue();
                if (precededByNegation(m, idx)) w = -w * 0.6;
                w *= degreeMultiplierBefore(m, idx);
                score += w;
                idx = m.indexOf(e.getKey(), idx + e.getKey().length());
            }
        }

        // ===== 判定标签 =====
        EmotionLabel label;
        String source;
        if (score <= -AMBIGUOUS_BAND) {
            label = EmotionLabel.NEGATIVE;
            source = l0 ? "L0" : "L1";
        } else if (score >= AMBIGUOUS_BAND) {
            label = EmotionLabel.POSITIVE;
            source = "L1";
        } else {
            // 歧义带：仅在「有情绪相关词但极性不清」或「假阳性易混词」且 LLM 可用时，L2 兜底精判
            label = EmotionLabel.NEUTRAL;
            source = "L1";
            boolean wantLlm = llmRuntimeConfig.isEnabled() && llmRuntimeConfig.hasApiKey()
                    && m.length() >= 6
                    && (AMBIGUOUS_TRIGGER.matcher(m).find() || FALSE_POSITIVE_PRONE.matcher(m).find())
                    && Math.abs(score) < AMBIGUOUS_BAND;
            if (wantLlm) {
                LlmResult r = llmClient.emoAnalyze(m);
                if (r.isOk()) {
                    EmotionLabel llmLabel = parseLabel(r.answer());
                    if (llmLabel != null) {
                        label = llmLabel;
                        source = "L2";
                        if (llmLabel == EmotionLabel.NEGATIVE) {
                            score = Math.min(score, -1.0);
                        } else if (llmLabel == EmotionLabel.POSITIVE) {
                            score = Math.max(score, 1.0);
                        } else {
                            score = 0.0;
                        }
                        log.info("I8 L2 精判：label={}, raw={}, sessionId={}", llmLabel, r.answer(), sessionId);
                    }
                }
            }
        }

        // ===== 连续消极计数 + 告警决策 =====
        return handleCounting(sessionId, label, score, source, message);
    }

    /**
     * 连续消极计数：达阈值且不在 60s 防抖期内 → 产生告警 payload（经 WS 广播给客服）。
     * 与 I5 转人工完全解耦：本方法只预警，绝不把 isTransferredToHuman 置真。
     */
    private EmotionDecision handleCounting(String sessionId, EmotionLabel label, double score,
                                           String source, String message) {
        if (sessionId == null || sessionId.isBlank()) {
            return EmotionDecision.of(label, score, source);
        }
        try {
            if (label == EmotionLabel.NEGATIVE) {
                String key = KEY_PREFIX + sessionId;
                Long n = stringRedisTemplate.opsForValue().increment(key);
                stringRedisTemplate.expire(key, Duration.ofSeconds(TTL_SECONDS));
                int count = n == null ? 1 : n.intValue();
                log.info("I8 连续消极情绪，当前次数={}，阈值={}。sessionId={}", count, NEGATIVE_THRESHOLD, sessionId);
                if (count >= NEGATIVE_THRESHOLD) {
                    if (!debounced(sessionId)) {
                        String payload = buildAlertPayload(sessionId, label, score, source, count, message);
                        markDebounced(sessionId);
                        resetCount(sessionId);
                        return EmotionDecision.alert(label, score, source, payload);
                    }
                    // 防抖期内：不重复广播，但重置计数避免持续累积
                    resetCount(sessionId);
                }
            } else {
                // 正面 / 中性：重置连续消极计数
                resetCount(sessionId);
            }
        } catch (Exception e) {
            log.warn("I8 计数异常，跳过告警。sessionId={}, cause={}", sessionId, e.getMessage());
        }
        return EmotionDecision.of(label, score, source);
    }

    private boolean debounced(String sessionId) {
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.hasKey(ALERT_PREFIX + sessionId));
        } catch (Exception e) {
            return false;
        }
    }

    private void markDebounced(String sessionId) {
        try {
            stringRedisTemplate.opsForValue().set(ALERT_PREFIX + sessionId, "1",
                    Duration.ofSeconds(ALERT_DEBOUNCE_SECONDS));
        } catch (Exception e) {
            log.warn("I8 防抖标记写入失败，跳过。sessionId={}, cause={}", sessionId, e.getMessage());
        }
    }

    private void resetCount(String sessionId) {
        try {
            stringRedisTemplate.delete(KEY_PREFIX + sessionId);
        } catch (Exception e) {
            log.warn("I8 计数重置失败，跳过。sessionId={}, cause={}", sessionId, e.getMessage());
        }
    }

    private String buildAlertPayload(String sessionId, EmotionLabel label, double score,
                                      String source, int count, String message) {
        JSONObject alert = new JSONObject();
        alert.set("type", "EMOTION_ALERT");
        alert.set("eventType", "emotion_alert");
        alert.set("sessionId", sessionId);
        alert.set("label", label.name());
        alert.set("score", score);
        alert.set("negativeCount", count);
        alert.set("source", source);
        String snippet = message.length() > 100 ? message.substring(0, 100) : message;
        alert.set("message", snippet);
        alert.set("timestamp", System.currentTimeMillis());
        return alert.toString();
    }

    /** 词前 3 字内是否出现否定词（用于极性翻转） */
    private boolean precededByNegation(String text, int idx) {
        if (idx < 1) return false;
        String before = text.substring(Math.max(0, idx - 3), idx);
        for (String n : NEGATION) {
            if (before.contains(n)) return true;
        }
        return false;
    }

    /** 词前 3 字内程度副词的最大倍率（无则 1.0） */
    private double degreeMultiplierBefore(String text, int idx) {
        if (idx < 1) return 1.0;
        String before = text.substring(Math.max(0, idx - 3), idx);
        double mult = 1.0;
        for (Map.Entry<String, Double> e : DEGREE_ADVERB.entrySet()) {
            if (before.contains(e.getKey())) {
                mult = Math.max(mult, e.getValue());
            }
        }
        return mult;
    }

    /** 从 LLM 输出（如「消极 0.92」）解析情绪标签 */
    private static EmotionLabel parseLabel(String ans) {
        if (ans == null) return null;
        if (ans.contains("消极")) return EmotionLabel.NEGATIVE;
        if (ans.contains("积极")) return EmotionLabel.POSITIVE;
        if (ans.contains("中性")) return EmotionLabel.NEUTRAL;
        return null;
    }
}
