package com.smart.ai.controller;

import com.smart.ai.config.LlmProviderResolver;
import com.smart.ai.config.LlmRuntimeConfig;
import com.smart.ai.entity.AiConfig;
import com.smart.ai.llm.LlmClient;
import com.smart.ai.llm.LlmResult;
import com.smart.ai.service.AiConfigService;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 运行时配置管理（管理员"AI 设置"页）。
 *
 * GET 返回当前生效配置（DB 优先、env 兜底），api-key 一律掩码不回显明文；
 * PUT 保存到 ai_config 表，运行时生效，无需重启；
 * POST /test 用当前配置实际调一次大模型，验证连通性。
 */
@RestController
@RequestMapping("/ai/config")
@RequiredArgsConstructor
public class AiConfigController {

    private final LlmRuntimeConfig llmRuntimeConfig;
    private final AiConfigService aiConfigService;
    private final LlmClient llmClient;

    /** 白名单键（与 LlmProperties / LlmRuntimeConfig 的 llm.* 对应），只允许改这些 */
    private static final List<String> KEYS = List.of(
            "llm.enabled", "llm.base-url", "llm.model", "llm.models", "llm.api-key",
            "llm.timeout-ms", "llm.max-tokens", "llm.context-limit");

    /**
     * 显式"清空该项"的哨兵值。
     *
     * 空字符串仍表示"不修改"（保留 DB 原值 / 回退 env）——前端的密钥输入框默认就是空的，
     * 若把空串当成清空，一次普通保存就会把密钥抹掉。清空必须走显式动作并传这个哨兵。
     */
    private static final String CLEAR_SENTINEL = "__CLEAR__";

    private static final Map<String, String> DEFAULT_DESC = new LinkedHashMap<>();
    static {
        DEFAULT_DESC.put("llm.enabled", "是否启用大模型主通道。false 时直接走 TF-IDF 知识库");
        DEFAULT_DESC.put("llm.base-url", "服务商基址，如 https://api.deepseek.com（可带 /v1）");
        DEFAULT_DESC.put("llm.model", "模型名，如 deepseek-chat");
        DEFAULT_DESC.put("llm.api-key", "API 密钥（仅保存时写入，读取接口返回掩码）");
        DEFAULT_DESC.put("llm.models", "可选模型清单（JSON 数组），前端用来自由增删模型");
        DEFAULT_DESC.put("llm.timeout-ms", "单次请求超时（毫秒），超时即降级");
        DEFAULT_DESC.put("llm.max-tokens", "生成上限");
        DEFAULT_DESC.put("llm.context-limit", "拼进提示词的知识条目上限");
    }

    @GetMapping
    public Result<Map<String, Object>> getConfig() {
        Map<String, String> dbValues = aiConfigService.getAllValues();
        Map<String, String> dbDesc = new HashMap<>();
        for (AiConfig c : aiConfigService.list()) {
            if (c.getConfigKey() != null) {
                dbDesc.put(c.getConfigKey(), c.getDescription());
            }
        }

        List<Map<String, Object>> items = new ArrayList<>();
        for (String key : KEYS) {
            String dbValue = dbValues.get(key);
            boolean fromDb = dbValue != null && !dbValue.trim().isEmpty();
            String effective = effectiveValue(key);

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key);
            item.put("value", maskIfKey(key, effective));
            item.put("dbValue", maskIfKey(key, dbValue));
            item.put("source", fromDb ? "db" : "env");
            item.put("description", dbDesc.getOrDefault(key, DEFAULT_DESC.get(key)));
            if (key.equals("llm.api-key")) {
                item.put("hasKey", effective != null && !effective.trim().isEmpty());
            }
            items.add(item);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("enabled", llmRuntimeConfig.isEnabled());
        return Result.success(result);
    }

    @PutMapping
    public Result<Void> updateConfig(@RequestBody Map<String, String> body) {
        Map<String, String> toSave = new HashMap<>();
        List<String> toClear = new ArrayList<>();
        for (Map.Entry<String, String> e : body.entrySet()) {
            String key = e.getKey();
            String value = e.getValue();
            if (!KEYS.contains(key) || value == null) {
                continue;
            }
            // 空串 = 不修改（保留 DB 原值或回退 env）。
            // 密钥输入框默认为空，若把空串当清空，一次普通保存就会把密钥抹掉。
            if (value.trim().isEmpty()) {
                continue;
            }
            if (CLEAR_SENTINEL.equals(value.trim())) {
                toClear.add(key);
                continue;
            }
            toSave.put(key, value.trim());
        }
        aiConfigService.saveValues(toSave);
        aiConfigService.removeKeys(toClear);
        return Result.success("配置已更新", null);
    }

    /**
     * 从当前生效的 base-url + api-key 拉取服务商模型列表（OpenAI 兼容的 /v1/models）。
     *
     * 仅管理员可调用；若服务商不支持 /v1/models 或当前未配置，则返回空列表。
     */
    @PostMapping("/fetch-models")
    public Result<List<String>> fetchModels() {
        return Result.success(llmClient.fetchAvailableModels());
    }

    /**
     * 只读摘要：给前端（含客户端聊天页）展示"当前用的是哪个模型"。
     *
     * 不返回任何敏感字段：base-url 只用于推断服务商名，密钥只回一个布尔值。
     */
    @GetMapping("/summary")
    public Result<Map<String, Object>> summary() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", llmRuntimeConfig.isEnabled());
        data.put("model", nullToEmpty(llmRuntimeConfig.getModel()));
        data.put("provider", LlmProviderResolver.detect(llmRuntimeConfig.getBaseUrl()));
        data.put("hasKey", llmRuntimeConfig.hasApiKey());
        return Result.success(data);
    }

    @PostMapping("/test")
    public Result<Map<String, Object>> testConnection() {
        LlmResult r = llmClient.testConnection();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", r.isOk());
        result.put("status", r.status() == null ? null : r.status().name());
        result.put("detail", r.detail());
        result.put("elapsedMs", r.elapsedMs());
        return Result.success(result);
    }

    /** 当前生效值（DB 优先，env 兜底） */
    private String effectiveValue(String key) {
        return switch (key) {
            case "llm.enabled" -> String.valueOf(llmRuntimeConfig.isEnabled());
            case "llm.base-url" -> llmRuntimeConfig.getBaseUrl();
            case "llm.model" -> llmRuntimeConfig.getModel();
            case "llm.api-key" -> llmRuntimeConfig.getApiKey();
            case "llm.models" -> aiConfigService.getValue("llm.models");
            case "llm.timeout-ms" -> String.valueOf(llmRuntimeConfig.getTimeoutMs());
            case "llm.max-tokens" -> String.valueOf(llmRuntimeConfig.getMaxTokens());
            case "llm.context-limit" -> String.valueOf(llmRuntimeConfig.getContextLimit());
            default -> null;
        };
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String maskIfKey(String key, String value) {
        if (!key.equals("llm.api-key") || value == null || value.trim().isEmpty()) {
            return value == null ? "" : value;
        }
        String v = value.trim();
        if (v.length() <= 4) {
            return "****";
        }
        return v.substring(0, 3) + "****" + v.substring(v.length() - 4);
    }
}
