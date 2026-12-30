package com.smart.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.ai.entity.AiConfig;
import com.smart.ai.mapper.AiConfigMapper;
import com.smart.ai.service.AiConfigService;
import com.smart.ai.config.AiConfigCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 运行时配置服务实现。
 *
 * 读库带 5 秒短缓存：对话路径每次消息都取一次配置，不能每次查库；
 * 保存时清缓存，下一次读取即生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiConfigServiceImpl extends ServiceImpl<AiConfigMapper, AiConfig> implements AiConfigService {

    /** 敏感值（如 llm.api-key）落库加解密；未配置主密钥时自身降级为明文透传 */
    private final AiConfigCipher configCipher;

    private static final long CACHE_TTL_MS = 5000;

    private volatile Map<String, String> cache = Collections.emptyMap();
    private volatile long lastLoadTime = 0;

    @Override
    public Map<String, String> getAllValues() {
        return new HashMap<>(ensureLoaded());
    }

    @Override
    public String getValue(String key) {
        return ensureLoaded().get(key);
    }

    @Override
    public void saveValues(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> e : values.entrySet()) {
            String key = e.getKey();
            String value = e.getValue();
            if (key == null || key.trim().isEmpty() || value == null) {
                continue;
            }
            key = key.trim();
            LambdaQueryWrapper<AiConfig> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(AiConfig::getConfigKey, key);
            AiConfig exist = this.getOne(wrapper);
            // 敏感键（如 llm.api-key）加密后再落库，非敏感键原样存储（代码评审报告 严重-3）
            String storedValue = configCipher.encryptIfNeeded(key, value);
            if (exist != null) {
                exist.setConfigValue(storedValue);
                this.updateById(exist);
            } else {
                AiConfig cfg = new AiConfig();
                cfg.setConfigKey(key);
                cfg.setConfigValue(storedValue);
                this.save(cfg);
            }
        }
        invalidate();
    }

    @Override
    public void removeKeys(Collection<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (String key : keys) {
            if (key == null || key.trim().isEmpty()) {
                continue;
            }
            LambdaQueryWrapper<AiConfig> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(AiConfig::getConfigKey, key.trim());
            changed |= this.remove(wrapper);
        }
        if (changed) {
            invalidate();
        }
    }

    private Map<String, String> ensureLoaded() {
        Map<String, String> cur = cache;
        if (System.currentTimeMillis() - lastLoadTime < CACHE_TTL_MS && !cur.isEmpty()) {
            return cur;
        }
        synchronized (this) {
            if (System.currentTimeMillis() - lastLoadTime < CACHE_TTL_MS && !cache.isEmpty()) {
                return cache;
            }
            List<AiConfig> list = this.list();
            Map<String, String> m = new HashMap<>();
            for (AiConfig c : list) {
                if (c.getConfigKey() != null) {
                    // 读路径统一解密：上层（LlmRuntimeConfig、掩码逻辑）拿到的始终是明文，
                    // 密文只存在于物理存储中（代码评审报告 严重-3）
                    m.put(c.getConfigKey(), configCipher.decryptIfNeeded(c.getConfigValue()));
                }
            }
            cache = m;
            lastLoadTime = System.currentTimeMillis();
            return cache;
        }
    }

    private void invalidate() {
        synchronized (this) {
            cache = Collections.emptyMap();
            lastLoadTime = 0;
        }
    }
}
