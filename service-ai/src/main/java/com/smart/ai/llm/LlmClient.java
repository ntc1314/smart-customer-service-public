package com.smart.ai.llm;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.smart.ai.config.LlmRuntimeConfig;
import com.smart.ai.entity.KnowledgeBase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 大模型客户端（OpenAI 兼容格式）。
 *
 * 设计约束：
 * 1. 服务商地址 / 模型名 / 密钥全部来自 {@link LlmRuntimeConfig}（DB 优先、.env 兜底），
 *    代码中零硬编码，换服务商或运行时改配置都不需改动本类
 * 2. 任何情况下不打印密钥。仅在启动期输出长度用于自检
 * 3. 不抛异常给调用方，一切失败都转成 {@link LlmResult}，由上层决定是否降级
 * 4. 采用 RAG 方式：把知识库条目作为上下文喂给模型，避免模型凭空编造业务规则
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LlmClient {

    private final LlmRuntimeConfig config;

    /**
     * 模型在知识库无依据时被要求输出的哨兵串。命中即降级到 TF-IDF。
     */
    private static final String NO_ANSWER_SENTINEL = "NO_ANSWER";

    private static final String SYSTEM_PROMPT = """
            你是一个企业智能客服助手。请严格依据下面提供的「知识库内容」回答用户问题。

            规则：
            1. 只能依据知识库内容回答，不得凭空编造任何业务规则、价格、时限或联系方式。
            2. 如果知识库内容不足以回答用户问题，只输出四个字符：NO_ANSWER，不要输出任何其他内容。
            3. 回答用简体中文，口吻礼貌简洁，控制在 150 字以内。
            4. 不要输出「根据知识库」「以上内容来自」这类元话术，直接回答用户。
            """;

    /**
     * Rerank 专用提示词（I3 第二步）。
     *
     * 要求只输出编号，有两个原因：
     * 1. 输出越短，token 消耗与延迟越低，Rerank 是高频路径，省下来的成本很可观；
     * 2. 纯数字便于解析，避免模型自由发挥导致解析失败。
     */
    private static final String RERANK_SYSTEM_PROMPT = """
            你是检索结果重排序器。给定一个用户问题和若干候选知识条目的「标准问法」，
            请选出语义上最能回答该用户问题的那一条。

            输出规则（严格遵守）：
            1. 只输出一个阿拉伯数字编号，不要输出解释、标点或任何其他文字。
            2. 如果所有候选项都与该用户问题无关，只输出 0。
            3. 只能从给定编号中选择，不得自行编号。
            """;

    /**
     * I8 情绪识别 L2 兜底专用提示词（Day 14）。
     *
     * 主路径用 L1 情感词典打分（零 LLM），仅在词典判不出极性、或命中「假阳性易混词」
     * （退款/投诉等仅为业务咨询，不代表真实情绪）时才调用本方法精判。
     * 输出越短成本越低：第一字段为固定三选一标签，第二字段为置信度小数，空格分隔即可。
     */
    private static final String EMOTION_SYSTEM_PROMPT = """
            你是一个中文客服对话情绪分类器。给定用户的一句话，判断其情绪极性。
            输出规则（严格遵守）：
            1. 第一字段为情绪标签，只能是：积极、中性、消极，三选一。
            2. 第二字段为置信度，0 到 1 之间的一位或两位小数。
            3. 两个字段用单个空格分隔，例如「消极 0.92」。不要输出任何其他文字、标点或解释。
            """;

    /**
     * 把 baseUrl 规范化成不带结尾 /v1 和斜杠的形式。
     *
     * 用户 .env 里可能写 https://api.deepseek.com 也可能写 https://api.deepseek.com/v1，
     * 两种都要能正确拼出 /v1/chat/completions，否则会 404。
     */
    String normalizeBaseUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.endsWith("/v1")) {
            s = s.substring(0, s.length() - 3);
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    String chatCompletionsUrl() {
        return normalizeBaseUrl(config.getBaseUrl()) + "/v1/chat/completions";
    }

    /**
     * 把知识库条目拼成上下文。只取前 contextLimit 条，避免上下文过长推高成本。
     */
    String buildContext(List<KnowledgeBase> knowledgeList) {
        if (knowledgeList == null || knowledgeList.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("【知识库内容】\n");
        int limit = Math.min(knowledgeList.size(), Math.max(1, config.getContextLimit()));
        for (int i = 0; i < limit; i++) {
            KnowledgeBase kb = knowledgeList.get(i);
            if (kb == null || kb.getQuestion() == null) {
                continue;
            }
            sb.append(i + 1).append(". 问：").append(kb.getQuestion().trim()).append('\n');
            if (kb.getAnswer() != null && !kb.getAnswer().trim().isEmpty()) {
                sb.append("   答：").append(kb.getAnswer().trim()).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * 调用大模型回答问题。失败一律返回带状态的 {@link LlmResult}，不抛异常。
     */
    public LlmResult answer(String question, List<KnowledgeBase> knowledgeList) {
        return answer(question, knowledgeList, "");
    }

    /**
     * 调用大模型回答问题，可附带多轮对话历史（创新 I4）。失败一律返回带状态的 {@link LlmResult}，不抛异常。
     *
     * @param history 之前若干轮对话文本（已格式化），可为空
     */
    public LlmResult answer(String question, List<KnowledgeBase> knowledgeList, String history) {
        long start = System.currentTimeMillis();

        if (!config.isEnabled()) {
            return LlmResult.fail(LlmResult.Status.DISABLED, 0L, "llm.enabled=false");
        }
        if (!config.hasApiKey()
                || config.getBaseUrl() == null || config.getBaseUrl().trim().isEmpty()
                || config.getModel() == null || config.getModel().trim().isEmpty()) {
            // 注意：只报告缺哪一项，不输出任何取值
            return LlmResult.fail(LlmResult.Status.NOT_CONFIGURED, 0L,
                    "baseUrlPresent=" + (config.getBaseUrl() != null && !config.getBaseUrl().isBlank())
                            + ", modelPresent=" + (config.getModel() != null && !config.getModel().isBlank())
                            + ", apiKeyPresent=" + config.hasApiKey());
        }

        try {
            JSONArray messages = new JSONArray();

            JSONObject sys = new JSONObject();
            sys.set("role", "system");
            sys.set("content", SYSTEM_PROMPT);
            messages.add(sys);

            JSONObject user = new JSONObject();
            user.set("role", "user");
            String context = buildContext(knowledgeList);
            // 创新 I4：把多轮对话历史拼到 Prompt 前部，帮助模型理解指代（它/这个/那款）
            String historyBlock = (history == null || history.isBlank()) ? "" :
                    ("以下是之前的对话历史，请结合上下文理解用户问题中的指代（如「它」「这个」「那款」）：\n" + history + "\n");
            String promptBody = historyBlock + (context.isEmpty() ? "" : (context + "\n"));
            user.set("content", promptBody.isEmpty()
                    ? ("用户问题：" + question)
                    : (promptBody + "用户问题：" + question));
            messages.add(user);

            JSONObject body = new JSONObject();
            body.set("model", config.getModel());
            body.set("messages", messages);
            body.set("max_tokens", config.getMaxTokens());
            body.set("temperature", config.getTemperature());
            body.set("stream", false);

            // Authorization 头只在内存中拼装，不记录到任何日志
            try (HttpResponse resp = HttpRequest.post(chatCompletionsUrl())
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + config.getApiKey().trim())
                    .timeout(config.getTimeoutMs())
                    .body(body.toString())
                    .execute()) {

                long elapsed = System.currentTimeMillis() - start;

                if (!resp.isOk()) {
                    // 响应体可能含服务商错误描述（401 密钥无效 / 402 余额不足 / 429 限流），
                    // 截断记录，且响应体本身不含我们的密钥
                    String snippet = resp.body() == null ? "" : resp.body();
                    if (snippet.length() > 300) {
                        snippet = snippet.substring(0, 300);
                    }
                    log.warn("LLM 调用返回非 2xx，将降级到 TF-IDF。status={}, elapsedMs={}, bodySnippet={}",
                            resp.getStatus(), elapsed, snippet);
                    return LlmResult.fail(LlmResult.Status.HTTP_ERROR, elapsed,
                            "http=" + resp.getStatus() + ", body=" + snippet);
                }

                String text = extractContent(resp.body());
                if (text == null) {
                    log.warn("LLM 响应结构异常，无法取出 content，将降级到 TF-IDF。elapsedMs={}", elapsed);
                    return LlmResult.fail(LlmResult.Status.PARSE_ERROR, elapsed, "content 缺失");
                }

                String trimmed = text.trim();
                if (trimmed.isEmpty() || trimmed.contains(NO_ANSWER_SENTINEL)) {
                    log.info("LLM 判定知识库无依据，将降级到 TF-IDF。elapsedMs={}", elapsed);
                    return LlmResult.fail(LlmResult.Status.NO_ANSWER, elapsed, "模型返回 NO_ANSWER");
                }

                return LlmResult.ok(trimmed, elapsed);
            }
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            boolean timeout = msg.toLowerCase().contains("time")
                    || e instanceof java.net.SocketTimeoutException;
            LlmResult.Status status = timeout ? LlmResult.Status.TIMEOUT : LlmResult.Status.ERROR;
            log.warn("LLM 调用失败，将降级到 TF-IDF。status={}, elapsedMs={}, cause={}", status, elapsed, msg);
            return LlmResult.fail(status, elapsed, msg);
        }
    }

    /**
     * Day 8-9 创新 I3 第二步：LLM Rerank（对 TF-IDF 召回的候选做语义重排序）。
     *
     * <p>为什么需要这一步：TF-IDF 只看字面重叠，遇到「怎么把钱退回来」vs「退款政策是什么」
     * 这类用词完全不同但语义一致的问题会漏召回；而 LLM 懂语义，能从候选里挑出真正相关的那条。
     * 只对 Top-N 候选打分（而不是全库），把语义理解的能力用在刀刃上，成本可控。
     *
     * <p>约定输出：候选编号（1 起）的纯数字字符串，全部不相关时输出 0。
     * 返回值 {@link LlmResult#answer()} 为编号字符串，调用方自行解析；
     * 任何失败都返回非 OK 的 {@link LlmResult}，不抛异常。
     *
     * @param question   用户原始问题
     * @param candidates TF-IDF 召回的候选条目（一般 10 条以内）
     */
    public LlmResult rerank(String question, List<KnowledgeBase> candidates) {
        long start = System.currentTimeMillis();

        if (candidates == null || candidates.isEmpty()) {
            return LlmResult.fail(LlmResult.Status.PARSE_ERROR, 0L, "候选列表为空");
        }
        if (!config.isEnabled()) {
            return LlmResult.fail(LlmResult.Status.DISABLED, 0L, "llm.enabled=false");
        }
        if (!config.hasApiKey()
                || config.getBaseUrl() == null || config.getBaseUrl().trim().isEmpty()
                || config.getModel() == null || config.getModel().trim().isEmpty()) {
            return LlmResult.fail(LlmResult.Status.NOT_CONFIGURED, 0L,
                    "baseUrlPresent=" + (config.getBaseUrl() != null && !config.getBaseUrl().isBlank())
                            + ", modelPresent=" + (config.getModel() != null && !config.getModel().isBlank())
                            + ", apiKeyPresent=" + config.hasApiKey());
        }

        // 候选编号从 1 起，符合模型阅读习惯；0 保留给「都不相关」
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < candidates.size(); i++) {
            KnowledgeBase kb = candidates.get(i);
            if (kb == null || kb.getQuestion() == null) {
                continue;
            }
            list.append(i + 1).append(". ").append(kb.getQuestion().trim());
            // Day 8-9 修正：只给「标准问法」时，模型对语义改写类问题（如"我想先免费用一段时间"
            // 对应"免费试用"）缺少判断依据，容易误判为"都不相关"(0)。补上人工标注的关键词，
            // 让模型拿到条目的核心主题，显著提升 Rerank 召回准度。
            if (kb.getKeywords() != null && !kb.getKeywords().trim().isEmpty()) {
                list.append(" [关键词：").append(kb.getKeywords().trim()).append(']');
            }
            list.append('\n');
        }

        try {
            JSONArray messages = new JSONArray();

            JSONObject sys = new JSONObject();
            sys.set("role", "system");
            sys.set("content", RERANK_SYSTEM_PROMPT);
            messages.add(sys);

            JSONObject user = new JSONObject();
            user.set("role", "user");
            user.set("content", "用户问题：" + question + "\n\n候选项：\n" + list);
            messages.add(user);

            JSONObject body = new JSONObject();
            body.set("model", config.getModel());
            body.set("messages", messages);
            // 只需要输出一个编号，token 给到 16 足够，temperature 取 0 保证结果稳定可复现
            body.set("max_tokens", 16);
            body.set("temperature", 0);
            body.set("stream", false);

            try (HttpResponse resp = HttpRequest.post(chatCompletionsUrl())
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + config.getApiKey().trim())
                    .timeout(config.getTimeoutMs())
                    .body(body.toString())
                    .execute()) {

                long elapsed = System.currentTimeMillis() - start;
                if (!resp.isOk()) {
                    String snippet = resp.body() == null ? "" : resp.body();
                    if (snippet.length() > 200) {
                        snippet = snippet.substring(0, 200);
                    }
                    log.warn("LLM Rerank 返回非 2xx，将回退为 TF-IDF 首名。http={}", resp.getStatus());
                    return LlmResult.fail(LlmResult.Status.HTTP_ERROR, elapsed,
                            "http=" + resp.getStatus() + ", body=" + snippet);
                }

                String text = extractContent(resp.body());
                if (text == null) {
                    return LlmResult.fail(LlmResult.Status.PARSE_ERROR, elapsed, "content 缺失");
                }

                // 模型可能夹带说明文字，用正则抽出第一个数字，避免严格解析把可用结果判成失败
                String trimmed = text.trim();
                Matcher m = Pattern.compile("\\d+").matcher(trimmed);
                if (!m.find()) {
                    log.warn("LLM Rerank 输出无法解析为编号，将回退为 TF-IDF 首名。raw={}", trimmed);
                    return LlmResult.fail(LlmResult.Status.PARSE_ERROR, elapsed, "输出非编号: " + trimmed);
                }
                return LlmResult.ok(m.group(), elapsed);
            }
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            boolean timeout = msg.toLowerCase().contains("time")
                    || e instanceof java.net.SocketTimeoutException;
            LlmResult.Status status = timeout ? LlmResult.Status.TIMEOUT : LlmResult.Status.ERROR;
            log.warn("LLM Rerank 调用失败，将回退为 TF-IDF 首名。status={}, elapsedMs={}, cause={}",
                    status, elapsed, msg);
            return LlmResult.fail(status, elapsed, msg);
        }
    }

    /**
     * Day 14 创新 I8：情绪极性分类（L2 兜底）。
     *
     * <p>主路径（L1 情感词典）零 LLM 即可判定大部分消息；本方法只在「词典判不出极性」
     * 或「假阳性易混词（退款/投诉等）」时由 {@code EmotionAnalysisService} 调用，用于精判/消解误判。
     * 任何失败都返回非 OK 的 {@link LlmResult}，不抛异常，调用方自行回退到 L1 结果。
     *
     * @param text 用户本轮消息
     */
    public LlmResult emoAnalyze(String text) {
        long start = System.currentTimeMillis();

        if (text == null || text.isBlank()) {
            return LlmResult.fail(LlmResult.Status.PARSE_ERROR, 0L, "空文本");
        }
        if (!config.isEnabled()) {
            return LlmResult.fail(LlmResult.Status.DISABLED, 0L, "llm.enabled=false");
        }
        if (!config.hasApiKey()
                || config.getBaseUrl() == null || config.getBaseUrl().trim().isEmpty()
                || config.getModel() == null || config.getModel().trim().isEmpty()) {
            return LlmResult.fail(LlmResult.Status.NOT_CONFIGURED, 0L,
                    "baseUrlPresent=" + (config.getBaseUrl() != null && !config.getBaseUrl().isBlank())
                            + ", modelPresent=" + (config.getModel() != null && !config.getModel().isBlank())
                            + ", apiKeyPresent=" + config.hasApiKey());
        }

        try {
            JSONArray messages = new JSONArray();

            JSONObject sys = new JSONObject();
            sys.set("role", "system");
            sys.set("content", EMOTION_SYSTEM_PROMPT);
            messages.add(sys);

            JSONObject user = new JSONObject();
            user.set("role", "user");
            user.set("content", "用户消息：" + text);
            messages.add(user);

            JSONObject body = new JSONObject();
            body.set("model", config.getModel());
            body.set("messages", messages);
            // 只输出「标签 置信度」两字段，token 给到 16 足够，temperature 取 0 保证可复现
            body.set("max_tokens", 16);
            body.set("temperature", 0);
            body.set("stream", false);

            try (HttpResponse resp = HttpRequest.post(chatCompletionsUrl())
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + config.getApiKey().trim())
                    .timeout(config.getTimeoutMs())
                    .body(body.toString())
                    .execute()) {

                long elapsed = System.currentTimeMillis() - start;
                if (!resp.isOk()) {
                    String snippet = resp.body() == null ? "" : resp.body();
                    if (snippet.length() > 200) {
                        snippet = snippet.substring(0, 200);
                    }
                    log.warn("LLM 情绪分类返回非 2xx，回退 L1。http={}", resp.getStatus());
                    return LlmResult.fail(LlmResult.Status.HTTP_ERROR, elapsed,
                            "http=" + resp.getStatus() + ", body=" + snippet);
                }

                String content = extractContent(resp.body());
                if (content == null) {
                    return LlmResult.fail(LlmResult.Status.PARSE_ERROR, elapsed, "content 缺失");
                }
                // 模型可能夹带说明文字，取首行并裁剪，调用方按关键词解析标签
                return LlmResult.ok(content.trim(), elapsed);
            }
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            boolean timeout = msg.toLowerCase().contains("time")
                    || e instanceof java.net.SocketTimeoutException;
            LlmResult.Status status = timeout ? LlmResult.Status.TIMEOUT : LlmResult.Status.ERROR;
            log.warn("LLM 情绪分类调用失败，回退 L1。status={}, elapsedMs={}, cause={}", status, elapsed, msg);
            return LlmResult.fail(status, elapsed, msg);
        }
    }

    /**
     * 连通性测试：只验证配置可用、HTTP 能连通（2xx 即成功），
     * 不喂知识库上下文、不解析回答内容，供"AI 设置"页测试按钮调用。
     */
    public LlmResult testConnection() {
        long start = System.currentTimeMillis();

        if (!config.isEnabled()) {
            return LlmResult.fail(LlmResult.Status.DISABLED, 0L, "llm.enabled=false");
        }
        if (!config.hasApiKey()
                || config.getBaseUrl() == null || config.getBaseUrl().trim().isEmpty()
                || config.getModel() == null || config.getModel().trim().isEmpty()) {
            // 只报告缺哪一项，不输出任何取值
            return LlmResult.fail(LlmResult.Status.NOT_CONFIGURED, 0L,
                    "baseUrlPresent=" + (config.getBaseUrl() != null && !config.getBaseUrl().isBlank())
                            + ", modelPresent=" + (config.getModel() != null && !config.getModel().isBlank())
                            + ", apiKeyPresent=" + config.hasApiKey());
        }

        try {
            JSONArray messages = new JSONArray();
            JSONObject user = new JSONObject();
            user.set("role", "user");
            user.set("content", "ping");
            messages.add(user);

            JSONObject body = new JSONObject();
            body.set("model", config.getModel());
            body.set("messages", messages);
            body.set("max_tokens", Math.min(Math.max(config.getMaxTokens(), 1), 16));
            body.set("temperature", 0);
            body.set("stream", false);

            try (HttpResponse resp = HttpRequest.post(chatCompletionsUrl())
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + config.getApiKey().trim())
                    .timeout(config.getTimeoutMs())
                    .body(body.toString())
                    .execute()) {

                long elapsed = System.currentTimeMillis() - start;
                if (!resp.isOk()) {
                    String snippet = resp.body() == null ? "" : resp.body();
                    if (snippet.length() > 300) {
                        snippet = snippet.substring(0, 300);
                    }
                    return LlmResult.fail(LlmResult.Status.HTTP_ERROR, elapsed,
                            "http=" + resp.getStatus() + ", body=" + snippet);
                }
                return LlmResult.ok("connection ok", elapsed);
            }
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            boolean timeout = msg.toLowerCase().contains("time")
                    || e instanceof java.net.SocketTimeoutException;
            LlmResult.Status status = timeout ? LlmResult.Status.TIMEOUT : LlmResult.Status.ERROR;
            return LlmResult.fail(status, elapsed, msg);
        }
    }

    /**
     * 从 OpenAI 兼容响应中取出 choices[0].message.content。
     */
    String extractContent(String responseBody) {
        if (responseBody == null || responseBody.trim().isEmpty()) {
            return null;
        }
        try {
            JSONObject root = JSONUtil.parseObj(responseBody);
            JSONArray choices = root.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                return null;
            }
            JSONObject first = choices.getJSONObject(0);
            if (first == null) {
                return null;
            }
            JSONObject message = first.getJSONObject("message");
            if (message == null) {
                return null;
            }
            return message.getStr("content");
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 从响应中取出服务商实际使用的模型名。
     *
     * DeepSeek 的 deepseek-chat 是别名，实际可能返回具体版本（如 deepseek-v4-flash）。
     * 论文写模型名时应以此为准。
     */
    public String extractActualModel(String responseBody) {
        if (responseBody == null) {
            return null;
        }
        try {
            return JSONUtil.parseObj(responseBody).getStr("model");
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 从服务商拉取可用模型列表（OpenAI 兼容 /v1/models）。
     *
     * 任何失败（未配置 / 非 2xx / 解析失败）都返回空列表，不抛异常，
     * 由上层决定如何提示用户。
     */
    public List<String> fetchAvailableModels() {
        if (!config.isEnabled()
                || !config.hasApiKey()
                || config.getBaseUrl() == null || config.getBaseUrl().trim().isEmpty()) {
            log.info("拉取模型列表前检查未通过：配置不完整");
            return Collections.emptyList();
        }

        String url = normalizeBaseUrl(config.getBaseUrl()) + "/v1/models";
        try (HttpResponse resp = HttpRequest.get(url)
                .header("Authorization", "Bearer " + config.getApiKey().trim())
                .timeout(config.getTimeoutMs())
                .execute()) {

            if (!resp.isOk()) {
                String snippet = resp.body() == null ? "" : resp.body();
                if (snippet.length() > 200) {
                    snippet = snippet.substring(0, 200);
                }
                log.warn("拉取模型列表失败，status={}，body={}", resp.getStatus(), snippet);
                return Collections.emptyList();
            }

            JSONObject root = JSONUtil.parseObj(resp.body());
            JSONArray data = root.getJSONArray("data");
            if (data == null || data.isEmpty()) {
                return Collections.emptyList();
            }

            List<String> models = new ArrayList<>();
            for (int i = 0; i < data.size(); i++) {
                JSONObject item = data.getJSONObject(i);
                if (item == null) {
                    continue;
                }
                String id = item.getStr("id");
                if (id != null && !id.trim().isEmpty()) {
                    models.add(id.trim());
                }
            }
            return models;
        } catch (Exception e) {
            log.warn("拉取模型列表异常：{}", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return Collections.emptyList();
        }
    }
}
