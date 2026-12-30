package com.smart.ai.config;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 由 base-url 推断服务商名称，仅用于界面展示与"你是什么模型"类问题的回答。
 *
 * 判断规则是"域名子串包含"，因此顺序敏感：DeepSeek 的 Anthropic 兼容端点
 * （https://api.deepseek.com/anthropic）必须落在 DeepSeek 规则上，不能被
 * Anthropic 规则抢先命中。
 *
 * 匹配不到时给出 neutral 的兜底文案，不猜。
 */
public final class LlmProviderResolver {

    private LlmProviderResolver() {
    }

    /** 有序：先判特定域名，再判通用关键词 */
    private static final Map<String, String> RULES = new LinkedHashMap<>();

    static {
        RULES.put("api.deepseek.com", "DeepSeek");
        RULES.put("dashscope.aliyuncs.com", "阿里云百炼（通义千问）");
        RULES.put("dashscope.aliyun.com", "阿里云百炼（通义千问）");
        RULES.put("bailian.aliyuncs.com", "阿里云百炼（通义千问）");
        RULES.put("api.moonshot.cn", "Moonshot AI（Kimi）");
        RULES.put("api.moonshot.ai", "Moonshot AI（Kimi）");
        RULES.put("open.bigmodel.cn", "智谱 AI（GLM）");
        RULES.put("bigmodel.cn", "智谱 AI（GLM）");
        RULES.put("ark.cn-beijing.volces.com", "火山方舟（豆包）");
        RULES.put("volces.com", "火山方舟（豆包）");
        RULES.put("volcengineapi.com", "火山方舟（豆包）");
        RULES.put("api.siliconflow.cn", "SiliconFlow");
        RULES.put("api.siliconflow.com", "SiliconFlow");
        RULES.put("siliconflow.cn", "SiliconFlow");
        RULES.put("siliconflow.com", "SiliconFlow");
        RULES.put("api.openai.com", "OpenAI");
        RULES.put("openrouter.ai", "OpenRouter");
        RULES.put("api.zhipuai.cn", "智谱 AI（GLM）");
        RULES.put("api.baichuan-ai.com", "百川智能");
        RULES.put("api.minimaxi.com", "MiniMax");
        RULES.put("api.minimax.chat", "MiniMax");
        RULES.put("api.lingyiwanwu.com", "零一万物");
        RULES.put("api.x.ai", "xAI（Grok）");
        RULES.put("api.anthropic.com", "Anthropic");
        RULES.put("localhost", "本地部署");
        RULES.put("127.0.0.1", "本地部署");
        RULES.put("host.docker.internal", "本地部署");
        RULES.put("ollama", "本地部署（Ollama）");
    }

    /** 无法识别时的兜底文案 */
    public static final String UNKNOWN_LABEL = "自定义服务商";

    /**
     * 推断服务商展示名。
     *
     * @param baseUrl 配置里的 base-url，可能带 /v1、可能为空
     * @return 服务商名；无法识别返回"自定义服务商"，入参为空返回 null
     */
    public static String detect(String baseUrl) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            return null;
        }
        String lower = baseUrl.trim().toLowerCase();
        for (Map.Entry<String, String> rule : RULES.entrySet()) {
            if (lower.contains(rule.getKey())) {
                return rule.getValue();
            }
        }
        return UNKNOWN_LABEL;
    }
}
