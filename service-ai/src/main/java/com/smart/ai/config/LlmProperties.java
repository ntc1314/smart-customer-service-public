package com.smart.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 大模型接入配置。
 *
 * 所有值一律从环境变量 / 配置中心读取，禁止在代码中硬编码服务商地址、模型名或密钥。
 * 对应环境变量：LLM_BASE_URL / LLM_MODEL / LLM_API_KEY，由 docker-compose.yml 从 .env 注入。
 *
 * 换服务商（通义千问 / Kimi / 智谱等 OpenAI 兼容端点）只需改 .env，本类与调用代码均不需改动。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "llm")
public class LlmProperties {

    /**
     * 是否启用 LLM 主通道。false 时直接走 TF-IDF，不发任何外部请求。
     */
    private boolean enabled = true;

    /**
     * 服务商基址。允许带或不带结尾的 /v1，代码侧会规范化。
     */
    private String baseUrl = "";

    /**
     * 模型名。注意：DeepSeek 的 deepseek-chat 是别名，实际返回的 model 字段可能是具体版本号。
     */
    private String model = "";

    /**
     * API 密钥。仅从环境变量注入，禁止落盘到任何配置文件、日志或文档。
     */
    private String apiKey = "";

    /**
     * 单次请求超时（毫秒）。超时即触发降级到 TF-IDF。
     */
    private int timeoutMs = 8000;

    /**
     * 生成上限，控制成本。
     */
    private int maxTokens = 512;

    /**
     * 采样温度。客服场景取低值，减少发散。
     */
    private double temperature = 0.3;

    /**
     * 拼进提示词的知识条目上限，防止上下文过长。
     */
    private int contextLimit = 20;

    // ==================== Day 8-9 创新 I3：混合检索 ====================

    /**
     * 检索模式：
     * <ul>
     *   <li>{@code hybrid}：混合检索（默认）。TF-IDF 向量召回 Top-N → LLM Rerank 精排 → 取最优。</li>
     *   <li>{@code full}：全量拼接（改造前的行为）。把全部知识条目一起塞给 LLM，用于 A/B 对比。</li>
     * </ul>
     */
    private String retrievalMode = "hybrid";

    /**
     * TF-IDF 召回的相似度下限（余弦相似度，0~1）。
     * 最高分仍低于此值即判定「未找到相关答案」，直接建议转人工，不再惊动 LLM，省一次外部调用。
     *
     * <p><b>取值依据（11 条知识库实测，见 diag_tfidf.py）</b>：有解问题的 Top1 余弦相似度中位数只有 0.203，
     * 最初按 0.3 设定会误杀 9/15 的正确召回。混合检索的分工是<b>召回求全、精排求准</b>：
     * 召回阶段宽松放行，把候选交给 Rerank 判断，才能真正发挥语义重排的价值。
     * 故下调为 0.1（0.1 时可召回 11/15，且知识库外问题的分数普遍低于此值）。
     */
    private double recallThreshold = 0.1;

    /**
     * TF-IDF 召回候选条数，交给 LLM Rerank 精排。
     */
    private int recallTopN = 10;

    /**
     * 是否启用混合检索模式（hybrid）。
     */
    public boolean isHybridMode() {
        return !"full".equalsIgnoreCase(retrievalMode);
    }

    /**
     * 密钥是否已配置。仅判断存在性，不暴露内容。
     */
    public boolean hasApiKey() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }

    /**
     * 密钥长度，仅用于启动期自检日志，不输出内容。
     */
    public int apiKeyLength() {
        return apiKey == null ? 0 : apiKey.trim().length();
    }
}
