package com.smart.ai.config;

import com.smart.ai.service.AiConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 大模型运行时配置视图。
 *
 * 让管理员在"AI 设置"页改的 DB 配置（ai_config 表）优先于 .env 注入的
 * {@link LlmProperties}。ai_config 对应项为空串时回退到环境变量。
 *
 * 提供与 {@link LlmProperties} 相同的 getter，使 {@code LlmClient} 只需替换
 * 注入类型即可，内部逻辑零改动。
 */
@Component
@RequiredArgsConstructor
public class LlmRuntimeConfig {

    private final LlmProperties env;
    private final AiConfigService aiConfigService;

    private static final String KEY_ENABLED = "llm.enabled";
    private static final String KEY_BASE_URL = "llm.base-url";
    private static final String KEY_MODEL = "llm.model";
    private static final String KEY_API_KEY = "llm.api-key";
    private static final String KEY_TIMEOUT = "llm.timeout-ms";
    private static final String KEY_MAX_TOKENS = "llm.max-tokens";
    private static final String KEY_TEMPERATURE = "llm.temperature";
    private static final String KEY_CONTEXT_LIMIT = "llm.context-limit";

    public boolean isEnabled() {
        return Boolean.parseBoolean(resolve(KEY_ENABLED, String.valueOf(env.isEnabled())));
    }

    public String getBaseUrl() {
        return resolve(KEY_BASE_URL, env.getBaseUrl());
    }

    public String getModel() {
        return resolve(KEY_MODEL, env.getModel());
    }

    public String getApiKey() {
        return resolve(KEY_API_KEY, env.getApiKey());
    }

    public boolean hasApiKey() {
        String key = getApiKey();
        return key != null && !key.trim().isEmpty();
    }

    public int getTimeoutMs() {
        return parse(KEY_TIMEOUT, env.getTimeoutMs());
    }

    public int getMaxTokens() {
        return parse(KEY_MAX_TOKENS, env.getMaxTokens());
    }

    public double getTemperature() {
        String v = resolve(KEY_TEMPERATURE, null);
        return v == null ? env.getTemperature() : Double.parseDouble(v.trim());
    }

    public int getContextLimit() {
        return parse(KEY_CONTEXT_LIMIT, env.getContextLimit());
    }

    /** DB 有非空值用 DB，否则用 fallback（可能为 null，此时表示 DB 无覆盖值） */
    private String resolve(String key, String fallback) {
        String v = aiConfigService.getValue(key);
        return (v != null && !v.trim().isEmpty()) ? v.trim() : fallback;
    }

    private int parse(String key, int fallback) {
        String v = resolve(key, null);
        if (v == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
