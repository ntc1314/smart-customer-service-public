package com.smart.ai.service.impl;

import com.smart.ai.entity.IntentRecord;
import com.smart.ai.entity.KnowledgeBase;
import com.smart.ai.config.LlmProviderResolver;
import com.smart.ai.config.LlmRuntimeConfig;
import com.smart.ai.feign.ChatFeignClient;
import com.smart.ai.feign.StaffFeignClient;
import com.smart.ai.llm.LlmClient;
import com.smart.ai.llm.LlmResult;
import com.smart.ai.context.ConversationContextService;
import com.smart.ai.intent.IntentTransferService;
import com.smart.ai.emotion.EmotionAnalysisService;
import com.smart.ai.service.AiService;
import com.smart.ai.service.IntentRecordService;
import com.smart.ai.service.KnowledgeBaseService;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * AI 意图识别服务实现
 * 基于关键词匹配 + TF-IDF 余弦相似度
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiServiceImpl implements AiService {

    private final KnowledgeBaseService knowledgeBaseService;
    private final IntentRecordService intentRecordService;
    private final LlmClient llmClient;
    private final StaffFeignClient staffFeignClient;
    private final ChatFeignClient chatFeignClient;
    private final LlmRuntimeConfig llmRuntimeConfig;
    // Day 8-9 创新 I3：TF-IDF 向量索引（召回）与检索算法参数
    private final com.smart.ai.retrieval.KnowledgeIndexService knowledgeIndexService;
    private final com.smart.ai.config.LlmProperties llmProperties;
    // Day 10-11 创新 I4/I5：多轮对话上下文 + 意图识别自动转人工
    private final ConversationContextService conversationContextService;
    private final IntentTransferService intentTransferService;
    // Day 14 创新 I8：情绪识别（L1 词典主路径 + L2 LLM 兜底）
    private final EmotionAnalysisService emotionAnalysisService;

    /** 回答通道标识：大模型主通道 */
    private static final String SOURCE_LLM = "LLM";

    /** 回答通道标识：I3 混合检索通道（TF-IDF 召回 + LLM Rerank） */
    private static final String SOURCE_HYBRID = "HYBRID";

    /** 回答通道标识：TF-IDF 降级兜底通道 */
    private static final String SOURCE_TFIDF = "TFIDF";

    /** 回答通道标识：未走任何检索通道（空消息 / 纯问候，直接回欢迎语） */
    private static final String SOURCE_NONE = "NONE";

    /** 回答通道标识：元问题（问客服自身身份 / 用的是什么模型），本地直接作答，不查知识库也不调 LLM */
    private static final String SOURCE_META = "META";

    /** 回答通道标识：I5 意图识别自动转人工 */
    private static final String SOURCE_I5 = "I5";

    /** I5 负面意图未达阈值时的安抚软回复（不计为转人工，仅安抚并累计一次负面计数） */
    private static final String I5_SOFT_REPLY =
            "抱歉，可能我刚才表述不够清楚。您方便再用一两句话描述一下具体想了解的内容吗？我会重新为您解答。";

    /** LLM 命中时的置信度。模型无法自评分，取固定值以便与 TF-IDF 分值区分 */
    private static final double LLM_CONFIDENCE = 0.9;

    /**
     * 置信度阈值：低于此值建议转人工
     */
    private static final double CONFIDENCE_THRESHOLD = 0.6;

    /**
     * I5 低置信阈值：最终置信度低于此值时不作答，直接自动转人工。
     * 与上面的 0.6 是有区别的两道线：0.6 决定「是否用知识库作答」，
     * 0.3 是「答案太不可信、必须转人工」的兜底线（规格：LLM 置信度 &lt;0.3 自动转人工）。
     */
    private static final double LOW_CONFIDENCE_THRESHOLD = 0.3;

    /**
     * 默认无法识别的回复
     */
    private static final String DEFAULT_UNABLE_REPLY = "抱歉，我暂时无法理解您的问题。已为您转接人工客服，请稍等...";

    /**
     * 默认欢迎语
     */
    private static final String DEFAULT_WELCOME_REPLY = "您好！我是智能客服，请问有什么可以帮您的？";

    /**
     * 中文分词正则（简单实现，按标点和空白拆分）
     */
    private static final Pattern TOKENIZE_PATTERN = Pattern.compile("[\\s,，。.！!？?；;：:、\\n\\r\\t]+");

    /**
     * 问候词词表。英文词加 \b 词边界，避免 hi 命中 which / this 等子串；
     * 中文无词边界概念，按子串匹配。
     */
    private static final Pattern GREETING_PATTERN = Pattern.compile(
            "你好|您好|嗨|在吗|在不在|请问|咨询|帮忙|\\bhi\\b|\\bhello\\b",
            Pattern.CASE_INSENSITIVE);

    /**
     * 标点与空白，用于剥离问候词后判断是否还剩实质内容
     */
    private static final Pattern TRIVIAL_CHARS_PATTERN = Pattern.compile(
            "[\\s\\p{Punct}，。！？；：、（）【】“”‘’…—]+");

    /**
     * 元问题：客户问客服自身身份 / 用的是什么模型。
     *
     * 这类问题知识库里不会有条目，交给 LLM 也答不准（系统提示词限定它只能依据知识库回答，
     * 于是会输出 NO_ANSWER 再降级到"转人工"）。与其让客户得到一个答非所问的转接提示，
     * 不如本地按当前运行配置直接作答。
     *
     * 三个分支：问模型|问身份/是不是机器人|问供应商。都要求出现"你/您/客服/助手"等主体词，
     * 避免"这个产品的模型是什么"这类业务问题被误判。
     */
    private static final Pattern META_PATTERN = Pattern.compile(
            "(你|您|客服|助手|机器人)\\S{0,6}(什么|啥|哪个|哪家|用的|基于|采用|采用什么)\\S{0,6}(模型|大模型|引擎|model|Model|MODEL)"
                    + "|(你|您)\\S{0,4}(是|叫)\\S{0,4}(谁|什么|机器人|人工智能|智能客服|ai|AI|gpt|GPT|chatgpt|ChatGPT|deepseek|kimi|Kimi|豆包|文心|通义|千问)"
                    + "|(?i)\\bwhat\\s+model\\b|(?i)\\bwhich\\s+model\\b");

    @Override
    public Map<String, Object> processMessage(String sessionId, String customerMessage) {
        if (customerMessage == null || customerMessage.trim().isEmpty()) {
            return buildResult("unknown", 0.0, DEFAULT_WELCOME_REPLY, false, SOURCE_NONE, null);
        }

        String trimmedMessage = customerMessage.trim();

        // 问候语检测
        if (isGreeting(trimmedMessage)) {
            return buildResult("greeting", 1.0, DEFAULT_WELCOME_REPLY, false, SOURCE_NONE, null);
        }

        // 元问题：问客服自身身份 / 用的什么模型。本地直接作答，不查知识库也不调 LLM
        if (META_PATTERN.matcher(trimmedMessage).find()) {
            return buildAndRecord(sessionId, customerMessage, "meta", 1.0,
                    buildMetaReply(), false, SOURCE_META, null);
        }

        // ===== Day 14 创新 I8：情绪识别（与 I5 意图转人工完全解耦，只做风险预警，不触发转人工） =====
        // 放在 I5 之前：确保被 I5 TRANSFER/SOFT 提前返回的消息也能被情绪计数捕获。
        // 主路径 L1 情感词典零 LLM、毫秒级；仅歧义/假阳性消息才走 L2 LLM 兜底，成本可控。
        try {
            EmotionAnalysisService.EmotionDecision i8 = emotionAnalysisService.evaluate(sessionId, trimmedMessage);
            if (i8.alertPayload != null) {
                try {
                    chatFeignClient.pushStaffAlert(i8.alertPayload);
                    log.info("I8 情绪告警已推送客服：sessionId={}, label={}, score={}",
                            sessionId, i8.label, i8.score);
                } catch (Exception e) {
                    log.warn("I8 情绪告警广播失败（不影响主流程）。sessionId={}, cause={}", sessionId, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("I8 情绪识别异常，跳过。sessionId={}, cause={}", sessionId, e.getMessage());
        }

        // ===== Day 10-11 创新 I5：意图识别自动转人工 =====
        // 在检索之前先判定：显式转人工立即转；连续负面意图达阈值自动转；正常提问重置计数。
        IntentTransferService.Decision i5 = intentTransferService.evaluate(sessionId, trimmedMessage);
        if (i5.type == IntentTransferService.Type.TRANSFER) {
            String reply = checkAndPrepareTransfer(sessionId);
            return buildAndRecord(sessionId, customerMessage, "unknown", 0.0,
                    reply, true, SOURCE_I5, i5.reason);
        }
        if (i5.type == IntentTransferService.Type.SOFT) {
            return buildAndRecord(sessionId, customerMessage, "unknown", 0.0,
                    I5_SOFT_REPLY, false, SOURCE_I5, i5.reason);
        }

        // ===== Day 10-11 创新 I4：取多轮对话历史，拼入后续 LLM Prompt =====
        String history = conversationContextService.getHistory(sessionId);

        // 获取所有启用的知识条目
        List<KnowledgeBase> knowledgeList = knowledgeBaseService.searchForMatch(trimmedMessage);

        if (knowledgeList == null || knowledgeList.isEmpty()) {
            log.warn("知识库为空，无法进行意图识别");
            return buildAndRecord(sessionId, customerMessage, "unknown", 0.0,
                    DEFAULT_UNABLE_REPLY, true, SOURCE_TFIDF, "知识库为空，无可用知识条目");
        }

        // ===== Day 8-9 创新 I3：混合检索主通道（TF-IDF 召回 → LLM Rerank → LLM 生成） =====
        // 返回 null 表示混合检索不可用（索引未就绪等），自动落到下方原有逻辑，保证行为不退化。
        if (llmProperties.isHybridMode()) {
            Map<String, Object> hybridResult =
                    hybridRetrieve(sessionId, customerMessage, trimmedMessage, knowledgeList, history);
            if (hybridResult != null) {
                return hybridResult;
            }
        }

        // 先用本地检索确认问题确实有知识库依据，再把相关条目交给 LLM。
        // 不能把全部知识条目直接交给模型，否则未知问题也可能被模型凭空生成答案。
        KnowledgeBase keywordMatch = keywordMatch(trimmedMessage, knowledgeList);
        Map.Entry<KnowledgeBase, Double> bestMatch = tfidfCosineSimilarityMatch(trimmedMessage, knowledgeList);
        boolean hasRelevantKnowledge = keywordMatch != null
                || (bestMatch != null && bestMatch.getValue() >= CONFIDENCE_THRESHOLD);

        if (hasRelevantKnowledge) {
            // ===== 主通道：LLM（RAG，把相关知识库条目作为上下文） =====
            // 任何失败（未配置 / 超时 / 非 2xx / 解析失败 / 模型判定无依据）都不抛异常，
            // 一律落到下方 TF-IDF 兜底，保证对外行为与改造前一致。
            List<KnowledgeBase> llmContext = selectLlmContext(keywordMatch, bestMatch);
            LlmResult llm = llmClient.answer(trimmedMessage, llmContext, history);
            if (llm.isOk()) {
                String ans = llm.answer();
                // Day 10-11 I4：记录本轮对话到上下文，供后续多轮指代理解
                conversationContextService.recordTurn(sessionId, customerMessage, ans);
                log.info("LLM 主通道命中，elapsedMs={}", llm.elapsedMs());
                return buildAndRecord(sessionId, customerMessage,
                        "llm_answer", LLM_CONFIDENCE, ans, false, SOURCE_LLM, null);
            }
            log.info("LLM 主通道未命中，降级到 TF-IDF。status={}, elapsedMs={}, detail={}",
                    llm.status(), llm.elapsedMs(), llm.detail());
            return tfidfFallback(sessionId, customerMessage, trimmedMessage, knowledgeList,
                    buildLlmDegradeReason(llm));
        } else {
            log.info("问题未命中知识库相关条目，跳过 LLM，进入 TF-IDF 兜底并建议转人工");
        }

        // ===== 降级通道：原有 TF-IDF 检索，逻辑保持不变 =====
        return tfidfFallback(sessionId, customerMessage, trimmedMessage, knowledgeList, null);
    }

    /**
     * Day 8-9 创新 I3：混合检索（Hybrid Retrieval）。
     *
     * <p>两阶段设计，兼顾「快」与「准」：
     * <ol>
     *   <li><b>召回（Recall）</b>：用预构建的 TF-IDF 向量索引做余弦相似度检索，毫秒级取回 Top-N 候选；
     *       预构建索引避免了改造前「每次查询都对全库重新分词、重算 DF/IDF」的开销。</li>
     *   <li><b>精排（Rerank）</b>：把 Top-N 候选交给 LLM 做语义重排序。TF-IDF 只看字面重叠，
     *       遇到「怎么把钱退给我」vs「退款政策是什么」这类用词不同但语义相同的问题会误判，
     *       LLM 能补上语义理解这一环。</li>
     * </ol>
     *
     * <p><b>阈值短路</b>：召回最高分仍低于阈值时，直接判定「未找到相关答案」并建议转人工，
     * 一次 LLM 都不调用 —— 既省成本，也避免模型在毫无依据时凭空编造。
     *
     * <p><b>降级链</b>：索引未就绪 / Rerank 失败 / LLM 生成失败，都会退回到已有的 TF-IDF 兜底逻辑，
     * 任何一步出问题都不会让客服机器人失去应答能力。
     *
     * @return 检索结果；返回 null 表示混合检索不可用，请调用方回退到原有逻辑
     */
    private Map<String, Object> hybridRetrieve(String sessionId, String customerMessage,
                                               String trimmedMessage, List<KnowledgeBase> knowledgeList,
                                               String history) {
        // 索引尚未构建（如 Redis 与数据库都不可用）时，交给原有逻辑处理，不硬撑
        if (knowledgeIndexService == null || !knowledgeIndexService.isReady()) {
            log.info("I3 索引未就绪，回退到原有检索逻辑");
            return null;
        }

        try {
            double threshold = llmProperties.getRecallThreshold();
            int topN = Math.max(1, llmProperties.getRecallTopN());

            // 关键词精确匹配（人工标注的强特征）优先于 TF-IDF 阈值短路判断：
            // 语义改写类问题（如"我想先免费用一段时间"对应"免费试用"）TF-IDF 余弦往往低于阈值，
            // 但只要命中人工标注关键词，就应直接采用，避免被误判为"知识库外"而转人工。
            KnowledgeBase keywordHit = keywordMatch(trimmedMessage, knowledgeList);
            if (keywordHit != null) {
                LlmResult kwLlm = llmClient.answer(trimmedMessage, List.of(keywordHit), history);
                if (kwLlm.isOk()) {
                    String ans = kwLlm.answer();
                    // Day 10-11 I4：记录本轮对话到上下文，供后续多轮指代理解
                    conversationContextService.recordTurn(sessionId, customerMessage, ans);
                    return buildAndRecord(sessionId, customerMessage, "llm_answer", 0.95,
                            ans, false, SOURCE_HYBRID, null);
                }
                String ans = keywordHit.getAnswer();
                conversationContextService.recordTurn(sessionId, customerMessage, ans);
                return buildAndRecord(sessionId, customerMessage, keywordHit.getCategory(), 0.95,
                        ans, false, SOURCE_HYBRID, buildLlmDegradeReason(kwLlm));
            }

            // ---------- 阶段一：TF-IDF 向量召回 ----------
            List<com.smart.ai.retrieval.ScoredKnowledge> candidates =
                    knowledgeIndexService.recall(trimmedMessage, topN, threshold);

            if (candidates.isEmpty()) {
                // 低于阈值：判定为知识库外问题。
                // Day 10-11 I4：若有多轮对话历史，召回为空很可能是代词指代（如"第一个/它/这个"），
                // 此时仍交给 LLM 结合历史解析（模型无依据会返回 NO_ANSWER 再转人工），避免误杀多轮追问。
                if (history != null && !history.isBlank()) {
                    log.info("I3 召回为空但存在对话历史，交由 LLM 结合上下文解析（I4 多轮指代）");
                    LlmResult llm = llmClient.answer(trimmedMessage, knowledgeList, history);
                    if (llm.isOk()) {
                        String ans = llm.answer();
                        // 记录本轮到上下文，保持多轮连贯
                        conversationContextService.recordTurn(sessionId, customerMessage, ans);
                        return buildAndRecord(sessionId, customerMessage, "llm_answer",
                                LLM_CONFIDENCE, ans, false, SOURCE_HYBRID, "召回为空-I4上下文兜底");
                    }
                    // LLM 也无依据 → 落到下方转人工
                } else {
                    log.info("I3 混合检索未找到相关答案（最高相似度低于阈值 {}），短路返回并建议转人工", threshold);
                }
                String transferReply = checkAndPrepareTransfer(sessionId);
                return buildAndRecord(sessionId, customerMessage, "unknown", 0.0,
                        transferReply, true, SOURCE_HYBRID,
                        "混合检索未找到相关答案（相似度 < " + threshold + "）");
            }

            KnowledgeBase selected;
            double confidence;
            String rerankNote = null;

            {
                // ---------- 阶段二：LLM Rerank 精排 ----------
                List<KnowledgeBase> candidateList = candidates.stream()
                        .map(com.smart.ai.retrieval.ScoredKnowledge::knowledge)
                        .collect(Collectors.toList());

                int picked = -1;
                // Rerank 明确回答 0 = 候选全都不相关。这与「调用失败」是两回事：
                // 失败时退回 TF-IDF 首名还能碰碰运气，但模型明确说都不相关却硬凑一条，
                // 等于逼它对着不相干的知识条目编答案 —— 那还不如直接转人工。
                boolean rerankSaysNone = false;
                LlmResult rerank = llmClient.rerank(trimmedMessage, candidateList);
                if (rerank.isOk()) {
                    try {
                        int n = Integer.parseInt(rerank.answer().trim());
                        if (n == 0) {
                            rerankSaysNone = true;
                        } else if (n >= 1 && n <= candidateList.size()) {
                            picked = n - 1;
                        }
                    } catch (NumberFormatException e) {
                        picked = -1;
                    }
                } else {
                    rerankNote = "Rerank降级:" + rerank.status();
                }

                if (rerankSaysNone) {
                    log.info("I3 Rerank 判定候选全部不相关，转为未找到相关答案并建议转人工");
                    String transferReply = checkAndPrepareTransfer(sessionId);
                    return buildAndRecord(sessionId, customerMessage, "unknown", 0.0,
                            transferReply, true, SOURCE_HYBRID, "Rerank 判定候选均不相关");
                }

                if (picked >= 0) {
                    selected = candidateList.get(picked);
                    confidence = candidates.get(picked).score();
                    log.info("I3 Rerank 命中，picked={}, score={}, elapsedMs={}",
                            picked, String.format("%.4f", confidence), rerank.elapsedMs());
                } else {
                    // Rerank 不可用（未配置 / 超时 / 输出 0）→ 退回 TF-IDF 首名，功能不受影响
                    selected = candidates.get(0).knowledge();
                    confidence = candidates.get(0).score();
                    log.info("I3 Rerank 未命中（{}），回退为 TF-IDF 首名 score={}",
                            rerank.status(), String.format("%.4f", confidence));
                }
            }

            // ---------- 阶段三：LLM 基于选中条目生成回答（RAG） ----------
            // 只喂选中的 1 条，而不是全库拼接：上下文更短、成本更低、也更不容易被无关条目带偏
            LlmResult llm = llmClient.answer(trimmedMessage, List.of(selected), history);
            if (llm.isOk()) {
                String ans = llm.answer();
                // Day 10-11 I4：记录本轮对话到上下文，供后续多轮指代理解
                conversationContextService.recordTurn(sessionId, customerMessage, ans);
                return buildAndRecord(sessionId, customerMessage, "llm_answer",
                        LLM_CONFIDENCE, ans, false, SOURCE_HYBRID, rerankNote);
            }

            // LLM 生成失败 → 直接采用检索到的条目原文，仍优于"无法回答"
            log.info("I3 LLM 生成未命中，采用检索条目原文。status={}, elapsedMs={}",
                    llm.status(), llm.elapsedMs());
            // I5 规格接线：最终置信度（检索得分）低于 0.3 时，说明该条目与问题相关性太弱，
            // 不再拿它硬答，直接自动转人工，避免"答非所问"。
            if (confidence < LOW_CONFIDENCE_THRESHOLD) {
                log.info("I5 低置信度自动转人工：confidence={} < {}",
                        String.format("%.4f", confidence), LOW_CONFIDENCE_THRESHOLD);
                String lowConfidenceReply = checkAndPrepareTransfer(sessionId);
                return buildAndRecord(sessionId, customerMessage, "unknown", confidence,
                        lowConfidenceReply, true, SOURCE_HYBRID,
                        "I5 低置信度(" + String.format("%.4f", confidence)
                                + " < " + LOW_CONFIDENCE_THRESHOLD + ")自动转人工");
            }
            String ans = selected.getAnswer();
            conversationContextService.recordTurn(sessionId, customerMessage, ans);
            return buildAndRecord(sessionId, customerMessage,
                    selected.getCategory(), confidence, ans, false, SOURCE_HYBRID,
                    buildLlmDegradeReason(llm));
        } catch (Exception e) {
            log.warn("I3 混合检索异常，回退到原有检索逻辑。cause={}", e.getMessage(), e);
            return null;
        }
    }

    /**
     * LLM 失败时的降级原因，供记录到 intent_record.reason。detail 截断到 200 字符。
     */
    private static String buildLlmDegradeReason(LlmResult llm) {
        String detail = llm.detail() == null ? "" : llm.detail();
        String reason = "LLM:" + llm.status() + " - " + detail;
        return reason.length() > 200 ? reason.substring(0, 200) : reason;
    }

    /**
     * 为 LLM 只提供本地检索得到的相关条目，避免把无关知识库内容当成答案依据。
     */
    private List<KnowledgeBase> selectLlmContext(KnowledgeBase keywordMatch,
                                                  Map.Entry<KnowledgeBase, Double> bestMatch) {
        LinkedHashSet<KnowledgeBase> selected = new LinkedHashSet<>();
        if (keywordMatch != null) {
            selected.add(keywordMatch);
        }
        if (bestMatch != null && bestMatch.getKey() != null) {
            selected.add(bestMatch.getKey());
        }
        return new ArrayList<>(selected);
    }

    /**
     * TF-IDF 降级兜底通道。
     *
     * 本方法体是改造前 processMessage 的原样搬迁（关键词快速匹配 + TF-IDF 余弦相似度 +
     * 置信度不足转人工），逻辑一行未改，仅补了 source 字段。LLM 不可用时行为与改造前完全一致。
     */
    private Map<String, Object> tfidfFallback(String sessionId, String customerMessage,
                                              String trimmedMessage, List<KnowledgeBase> knowledgeList,
                                              String llmDegradeReason) {
        // 第一步：关键词快速匹配
        KnowledgeBase keywordMatch = keywordMatch(trimmedMessage, knowledgeList);
        if (keywordMatch != null) {
            return buildAndRecord(sessionId, customerMessage,
                    keywordMatch.getCategory(), 0.95, keywordMatch.getAnswer(), false, SOURCE_TFIDF,
                    llmDegradeReason);
        }

        // 第二步：TF-IDF 余弦相似度匹配
        Map.Entry<KnowledgeBase, Double> bestMatch = tfidfCosineSimilarityMatch(trimmedMessage, knowledgeList);

        if (bestMatch != null && bestMatch.getValue() >= CONFIDENCE_THRESHOLD) {
            return buildAndRecord(sessionId, customerMessage,
                    bestMatch.getKey().getCategory(), bestMatch.getValue(),
                    bestMatch.getKey().getAnswer(), false, SOURCE_TFIDF, llmDegradeReason);
        }

        // 置信度不足，建议转人工
        if (bestMatch != null) {
            // 尝试查询可用客服，如果有则返回转人工提示
            String transferReply = checkAndPrepareTransfer(sessionId);
            String reason = llmDegradeReason != null ? llmDegradeReason : "置信度不足转人工";
            return buildAndRecord(sessionId, customerMessage,
                    bestMatch.getKey().getCategory(), bestMatch.getValue(),
                    transferReply, true, SOURCE_TFIDF, reason);
        }

        String transferReply = checkAndPrepareTransfer(sessionId);
        String reason = llmDegradeReason != null ? llmDegradeReason : "未命中知识库相关条目";
        return buildAndRecord(sessionId, customerMessage, "unknown", 0.0,
                transferReply, true, SOURCE_TFIDF, reason);
    }

    /**
     * 检查可用客服并准备转人工回复
     */
    private String checkAndPrepareTransfer(String sessionId) {
        // 先确认会话仍有效，避免对已关闭会话重复建议转人工
        try {
            Result<Map<String, Object>> sessionResult = chatFeignClient.getSession(sessionId);
            if (sessionResult != null && sessionResult.getCode() == 200 && sessionResult.getData() != null
                    && "closed".equals(sessionResult.getData().get("status"))) {
                log.info("会话已关闭，不再建议转人工: sessionId={}", sessionId);
                return "会话已结束，感谢您的咨询。";
            }
        } catch (Exception e) {
            log.warn("查询会话状态失败，继续转人工流程: sessionId={}, error={}", sessionId, e.getMessage());
        }

        try {
            Result<List<Map<String, Object>>> staffResult = staffFeignClient.getAvailableStaff(null);
            if (staffResult != null && staffResult.getCode() == 200 && staffResult.getData() != null && !staffResult.getData().isEmpty()) {
                log.info("查询到可用客服 {} 人，准备转人工", staffResult.getData().size());
                return "抱歉，我暂时无法理解您的问题。正在为您转接人工客服，请稍等...";
            } else {
                log.warn("当前无可用客服，转人工请求可能需要排队");
                return "抱歉，我暂时无法理解您的问题。当前客服繁忙，已为您转接人工，请稍等...";
            }
        } catch (Exception e) {
            log.error("查询可用客服失败，使用默认转人工回复: {}", e.getMessage());
            return DEFAULT_UNABLE_REPLY;
        }
    }

    /**
     * 关键词快速匹配
     * 检查客户消息中是否包含知识条目的关键词
     */
    /**
     * 关键词快速匹配（改进版：多条目命中时取最优，而非首条命中）。
     *
     * <p>旧实现是"命中任意一个关键词就立刻返回第一条"，当多个知识条目共享同一个 2-gram 关键词时
     * （如"产品价格"同时命中条目4的"产品"与条目5的"价格"；"免费用"同时命中条目5的"费用"与条目6的"免费"），
     * ID 较小的条目会抢答，导致答非所问。改进为综合打分选最优：
     * <ol>
     *   <li>优先匹配关键词数量多者；</li>
     *   <li>同分时，匹配到的关键词越稀有（IDF 越高，即越专有）越优先 —— 专有关键词比通用词更可信；</li>
     *   <li>仍同分时，用 TF-IDF 余弦相似度决胜，语义更贴近者优先。</li>
     * </ol>
     */
    private KnowledgeBase keywordMatch(String message, List<KnowledgeBase> knowledgeList) {
        String lowerMessage = message.toLowerCase();

        // 预计算各关键词的文档频率 DF（出现在几个条目里），用于算 IDF（稀有度）
        Map<String, Integer> kwDf = new HashMap<>();
        int total = knowledgeList.size();
        for (KnowledgeBase kb : knowledgeList) {
            if (kb.getKeywords() == null || kb.getKeywords().trim().isEmpty()) {
                continue;
            }
            Set<String> uniq = new HashSet<>(Arrays.asList(kb.getKeywords().split("[,，;；|]")));
            uniq.removeIf(String::isEmpty);
            uniq.forEach(k -> kwDf.merge(k.toLowerCase(), 1, Integer::sum));
        }

        int bestCount = 0;
        double bestScore = -1.0;
        KnowledgeBase bestKb = null;

        for (KnowledgeBase kb : knowledgeList) {
            String keywords = kb.getKeywords();
            if (keywords == null || keywords.trim().isEmpty()) {
                continue;
            }

            String[] keywordArray = keywords.split("[,，;；|]");
            int matchCount = 0;
            double maxKwIdf = 0.0;
            boolean hasLong = false;
            for (String keyword : keywordArray) {
                String trimmedKeyword = keyword.trim().toLowerCase();
                if (trimmedKeyword.isEmpty() || !lowerMessage.contains(trimmedKeyword)) {
                    continue;
                }
                matchCount++;
                if (trimmedKeyword.length() >= 2) {
                    hasLong = true;
                }
                // 稀有度：只在越少的条目里出现，IDF 越高
                int df = kwDf.getOrDefault(trimmedKeyword, 1);
                double idf = Math.log((double) (total + 1) / (df + 1)) + 1;
                maxKwIdf = Math.max(maxKwIdf, idf);
            }

            // 合格条件与旧逻辑一致：≥2 个关键词，或 1 个且为 2 字以上业务词
            boolean qualifies = matchCount >= 2 || (matchCount == 1 && hasLong);
            if (!qualifies) {
                continue;
            }

            // 评分 = 匹配数(主) * 10 + 命中关键词最高 IDF(稀有度决胜)；同分再用语义余弦决胜
            double score = matchCount * 10.0 + maxKwIdf;
            if (score > bestScore + 1e-9
                    || (Math.abs(score - bestScore) <= 1e-9 && bestKb != null
                        && similarityToQuery(message, kb) > similarityToQuery(message, bestKb) + 1e-9)) {
                bestScore = score;
                bestKb = kb;
                bestCount = matchCount;
            }
        }

        return bestKb;
    }

    /**
     * 计算单条知识条目与用户问题的 TF-IDF 余弦相似度（idf 取 1，仅用于关键词歧义时的语义决胜）。
     */
    private double similarityToQuery(String query, KnowledgeBase kb) {
        List<String> qTokens = tokenize(query);
        if (qTokens.isEmpty()) {
            return 0.0;
        }
        Map<String, Double> qTf = computeTf(qTokens);
        Map<String, Double> qVec = new HashMap<>();
        for (Map.Entry<String, Double> e : qTf.entrySet()) {
            qVec.put(e.getKey(), e.getValue());
        }
        double qNorm = norm(qVec);
        if (qNorm == 0) {
            return 0.0;
        }

        String docText = kb.getQuestion();
        if (kb.getKeywords() != null && !kb.getKeywords().trim().isEmpty()) {
            docText += " " + kb.getKeywords();
        }
        List<String> dTokens = tokenize(docText);
        if (dTokens.isEmpty()) {
            return 0.0;
        }
        Map<String, Double> dTf = computeTf(dTokens);
        Map<String, Double> dVec = new HashMap<>();
        for (Map.Entry<String, Double> e : dTf.entrySet()) {
            dVec.put(e.getKey(), e.getValue());
        }
        double dNorm = norm(dVec);
        if (dNorm == 0) {
            return 0.0;
        }
        return cosineSimilarity(qVec, qNorm, dVec, dNorm);
    }


    /**
     * TF-IDF 余弦相似度匹配
     */
    private Map.Entry<KnowledgeBase, Double> tfidfCosineSimilarityMatch(String query, List<KnowledgeBase> knowledgeList) {
        // 对查询文本分词
        List<String> queryTokens = tokenize(query);

        if (queryTokens.isEmpty()) {
            return null;
        }

        // 计算查询文本的 TF
        Map<String, Double> queryTf = computeTf(queryTokens);

        // 计算文档频率 DF
        Map<String, Integer> df = computeDf(knowledgeList);

        // 计算 IDF
        int totalDocs = knowledgeList.size();
        Map<String, Double> idf = new HashMap<>();
        for (Map.Entry<String, Integer> entry : df.entrySet()) {
            idf.put(entry.getKey(), Math.log((double) (totalDocs + 1) / (entry.getValue() + 1)) + 1);
        }

        // 计算查询文本的 TF-IDF 向量
        Map<String, Double> queryTfidf = new HashMap<>();
        for (Map.Entry<String, Double> entry : queryTf.entrySet()) {
            String term = entry.getKey();
            double idfVal = idf.getOrDefault(term, 1.0);
            queryTfidf.put(term, entry.getValue() * idfVal);
        }

        // 计算查询向量的模
        double queryNorm = norm(queryTfidf);
        if (queryNorm == 0) {
            return null;
        }

        // 对每个知识条目计算相似度
        KnowledgeBase bestKb = null;
        double bestSimilarity = 0.0;

        for (KnowledgeBase kb : knowledgeList) {
            // 将问题和关键词合并作为文档
            String docText = kb.getQuestion();
            if (kb.getKeywords() != null && !kb.getKeywords().trim().isEmpty()) {
                docText += " " + kb.getKeywords();
            }

            List<String> docTokens = tokenize(docText);
            if (docTokens.isEmpty()) {
                continue;
            }

            Map<String, Double> docTf = computeTf(docTokens);

            Map<String, Double> docTfidf = new HashMap<>();
            for (Map.Entry<String, Double> entry : docTf.entrySet()) {
                String term = entry.getKey();
                double idfVal = idf.getOrDefault(term, 1.0);
                docTfidf.put(term, entry.getValue() * idfVal);
            }

            double docNorm = norm(docTfidf);
            if (docNorm == 0) {
                continue;
            }

            // 计算余弦相似度
            double similarity = cosineSimilarity(queryTfidf, queryNorm, docTfidf, docNorm);

            if (similarity > bestSimilarity) {
                bestSimilarity = similarity;
                bestKb = kb;
            }
        }

        if (bestKb != null) {
            return new AbstractMap.SimpleEntry<>(bestKb, bestSimilarity);
        }

        return null;
    }

    /**
     * 简单中文分词（按标点和空白拆分 + 单字拆分）
     */
    private List<String> tokenize(String text) {
        String[] parts = TOKENIZE_PATTERN.split(text.toLowerCase());
        List<String> tokens = new ArrayList<>();

        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            // 添加完整词
            tokens.add(part);
            // 如果是中文，拆分为2-gram
            if (part.length() >= 2) {
                for (int i = 0; i < part.length() - 1; i++) {
                    tokens.add(part.substring(i, i + 2));
                }
            }
        }

        // 过滤停用词
        return tokens.stream()
                .filter(t -> !STOP_WORDS.contains(t))
                .collect(Collectors.toList());
    }

    /**
     * 计算 TF（词频）
     */
    private Map<String, Double> computeTf(List<String> tokens) {
        Map<String, Double> tf = new HashMap<>();
        int totalTokens = tokens.size();

        for (String token : tokens) {
            tf.merge(token, 1.0, Double::sum);
        }

        // 归一化
        for (Map.Entry<String, Double> entry : tf.entrySet()) {
            entry.setValue(entry.getValue() / totalTokens);
        }

        return tf;
    }

    /**
     * 计算文档频率 DF
     */
    private Map<String, Integer> computeDf(List<KnowledgeBase> knowledgeList) {
        Map<String, Integer> df = new HashMap<>();

        for (KnowledgeBase kb : knowledgeList) {
            String docText = kb.getQuestion();
            if (kb.getKeywords() != null) {
                docText += " " + kb.getKeywords();
            }

            List<String> tokens = tokenize(docText);
            Set<String> uniqueTokens = new HashSet<>(tokens);

            for (String token : uniqueTokens) {
                df.merge(token, 1, Integer::sum);
            }
        }

        return df;
    }

    /**
     * 计算向量的L2范数
     */
    private double norm(Map<String, Double> vector) {
        double sum = 0.0;
        for (double val : vector.values()) {
            sum += val * val;
        }
        return Math.sqrt(sum);
    }

    /**
     * 计算两个向量的余弦相似度
     */
    private double cosineSimilarity(Map<String, Double> vec1, double norm1,
                                     Map<String, Double> vec2, double norm2) {
        if (norm1 == 0 || norm2 == 0) {
            return 0.0;
        }

        double dotProduct = 0.0;
        for (Map.Entry<String, Double> entry : vec1.entrySet()) {
            Double val2 = vec2.get(entry.getKey());
            if (val2 != null) {
                dotProduct += entry.getValue() * val2;
            }
        }

        return dotProduct / (norm1 * norm2);
    }

    /**
     * 问候语检测
     */
    private boolean isGreeting(String message) {
        if (message == null || !GREETING_PATTERN.matcher(message).find()) {
            return false;
        }
        // 剥离问候词后若还剩实质内容，说明这是一句带问候前缀的真实提问
        // （如"请问如何重置密码？"），应继续走知识库匹配而不是回欢迎语
        String residual = GREETING_PATTERN.matcher(message).replaceAll("");
        residual = TRIVIAL_CHARS_PATTERN.matcher(residual).replaceAll("");
        return residual.length() < 2;
    }

    /**
     * 元问题（"你是什么模型"）的固定回答，内容来自当前运行配置，不是硬编码模型名。
     */
    private String buildMetaReply() {
        String rawModel = llmRuntimeConfig.getModel();
        String model = rawModel == null ? "" : rawModel.trim();
        String provider = LlmProviderResolver.detect(llmRuntimeConfig.getBaseUrl());

        boolean llmReady = llmRuntimeConfig.isEnabled() && !model.isEmpty() && llmRuntimeConfig.hasApiKey();
        if (!llmReady) {
            return "您好，我目前运行在「知识库模式」：回答直接来自本站知识库的检索结果，"
                    + "未调用外部大模型。如需人工服务，可以点击「转人工」。请问有什么可以帮您？";
        }

        boolean genericProvider = provider == null || provider.isBlank()
                || LlmProviderResolver.UNKNOWN_LABEL.equals(provider);
        String who = genericProvider
                ? "「" + model + "」大模型"
                : provider + "提供的「" + model + "」大模型";
        return "您好，我是由" + who + "驱动的企业智能客服助手。回答时我会先在本站知识库检索依据，"
                + "再交由模型组织成自然语言；知识库没有依据的问题我会转接人工客服，不会凭空编造。"
                + "请问有什么可以帮您？";
    }

    /**
     * 构建结果
     */
    private Map<String, Object> buildResult(String intent, double confidence, String answer,
                                            boolean isTransferred, String source, String reason) {
        Map<String, Object> result = new HashMap<>();
        result.put("intent", intent);
        result.put("confidence", BigDecimal.valueOf(confidence).setScale(4, RoundingMode.HALF_UP));
        result.put("answer", answer);
        result.put("isTransferredToHuman", isTransferred);
        result.put("source", source);
        result.put("reason", reason);
        // 附带当前模型信息，便于调用方（聊天页）展示"由哪个模型回答"
        result.put("model", llmRuntimeConfig.getModel() == null ? "" : llmRuntimeConfig.getModel().trim());
        result.put("provider", LlmProviderResolver.detect(llmRuntimeConfig.getBaseUrl()));
        return result;
    }

    /**
     * 构建结果并记录
     */
    private Map<String, Object> buildAndRecord(String sessionId, String customerMessage,
                                                String intent, double confidence, String answer,
                                                boolean isTransferred, String source, String reason) {
        // 记录意图识别结果
        IntentRecord record = new IntentRecord();
        record.setSessionId(sessionId);
        record.setCustomerMessage(customerMessage);
        record.setRecognizedIntent(intent);
        record.setConfidence(BigDecimal.valueOf(confidence).setScale(4, RoundingMode.HALF_UP));
        record.setResponseContent(answer);
        record.setIsTransferredToHuman(isTransferred ? 1 : 0);
        record.setSource(source);
        record.setReason(reason);
        intentRecordService.addRecord(record);

        return buildResult(intent, confidence, answer, isTransferred, source, reason);
    }

    /**
     * 中文停用词
     */
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "的", "了", "在", "是", "我", "有", "和", "就", "不", "人", "都", "一", "一个",
            "上", "也", "很", "到", "说", "要", "去", "你", "会", "着", "没有", "看",
            "好", "自己", "这", "他", "她", "它", "吗", "吧", "呢", "啊", "呀", "哦",
            "那", "什么", "怎么", "这个", "那个", "可以", "能", "想", "请", "问",
            "the", "a", "an", "is", "are", "was", "were", "be", "been", "being",
            "have", "has", "had", "do", "does", "did", "will", "would", "shall",
            "should", "can", "could", "may", "might", "must", "i", "you", "he",
            "she", "it", "we", "they", "me", "him", "her", "us", "them", "my",
            "your", "his", "its", "our", "their", "and", "or", "but", "if"
    ));
}
