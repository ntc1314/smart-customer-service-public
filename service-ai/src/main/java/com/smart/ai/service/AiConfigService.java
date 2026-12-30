package com.smart.ai.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.ai.entity.AiConfig;

import java.util.Collection;
import java.util.Map;

/**
 * AI 运行时配置服务
 */
public interface AiConfigService extends IService<AiConfig> {

    /**
     * 全部配置的 key -> value（含空值项，空串表示回退到环境变量）。带短缓存。
     */
    Map<String, String> getAllValues();

    /**
     * 取单个配置值，无记录返回 null。
     */
    String getValue(String key);

    /**
     * 批量保存（按 key upsert），并清缓存。
     *
     * @param values key -> value；value 为 null 的项跳过（不改动原值）。
     */
    void saveValues(Map<String, String> values);

    /**
     * 删除配置项（按 key），并清缓存。删除后该项回退到环境变量值。
     *
     * @param keys 需要删除的 key；null / 空集合直接返回。
     */
    void removeKeys(Collection<String> keys);
}
