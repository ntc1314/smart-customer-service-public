package com.smart.chat.service;

import com.smart.chat.feign.AuthFeignClient;
import com.smart.common.constant.CommonConst;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 转人工相关系统配置读取（业务配置，不是会话字段）。
 *
 * <p>开关「AI 移交人工是否需要客服确认」存放在系统配置中心（auth 服务的 system_config），
 * 管理员可在后台随时切换。此处带短缓存读取，避免每次转人工都产生一次跨服务调用；
 * 配置中心不可用时降级为本地配置 {@code chat.transfer.ai-need-confirm}（默认 false），
 * 保证转人工主流程不被配置中心故障阻断。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferConfigService {

    private final AuthFeignClient authFeignClient;

    /** 本地兜底值：配置中心不可用或未配置时使用 */
    @Value("${chat.transfer.ai-need-confirm:false}")
    private boolean defaultAiNeedConfirm;

    /** 接入模式本地兜底值：auto-系统自动分配（默认，企业普遍默认自动接单）；manual-手动接待 */
    @Value("${chat.reception.mode:auto}")
    private String defaultReceptionMode;

    /** 缓存有效期（毫秒）：配置变更最多延迟这么久生效，或调用 evictCache 立即生效 */
    private static final long CACHE_TTL_MILLIS = 30_000L;

    private volatile Boolean cachedNeedConfirm;
    private volatile long cachedAtMillis = 0L;

    private volatile String cachedReceptionMode;
    private volatile long cachedModeAtMillis = 0L;

    /**
     * AI 自动转人工时，是否需要目标客服确认后才接入。
     *
     * @return true-弹出确认框等待客服确认；false-直接分配给空闲客服
     */
    public boolean isAiTransferNeedConfirm() {
        long now = System.currentTimeMillis();
        Boolean cached = cachedNeedConfirm;
        if (cached != null && now - cachedAtMillis < CACHE_TTL_MILLIS) {
            return cached;
        }
        boolean value = loadFromConfigCenter();
        cachedNeedConfirm = value;
        cachedAtMillis = now;
        return value;
    }

    /** 管理员改动配置后调用，让新值立即生效 */
    public void evictCache() {
        cachedNeedConfirm = null;
        cachedAtMillis = 0L;
        cachedReceptionMode = null;
        cachedModeAtMillis = 0L;
    }

    /**
     * 客服接入模式总开关：auto-系统自动把排队会话分配给空闲客服；manual-由客服手动接待。
     * 覆盖所有转人工来源（访客手动 + AI 自动）。
     *
     * @return true-自动接入；false-手动接待
     */
    public boolean isAutoReception() {
        long now = System.currentTimeMillis();
        String cached = cachedReceptionMode;
        if (cached != null && now - cachedModeAtMillis < CACHE_TTL_MILLIS) {
            return CommonConst.RECEPTION_MODE_AUTO.equals(cached);
        }
        String value = loadReceptionModeFromConfigCenter();
        cachedReceptionMode = value;
        cachedModeAtMillis = now;
        return CommonConst.RECEPTION_MODE_AUTO.equals(value);
    }

    private boolean loadFromConfigCenter() {
        try {
            Result<String> result = authFeignClient.getConfigValue(CommonConst.CONFIG_AI_TRANSFER_NEED_CONFIRM);
            if (result != null && result.getCode() == 200 && result.getData() != null && !result.getData().isBlank()) {
                return Boolean.parseBoolean(result.getData().trim());
            }
        } catch (Exception e) {
            log.warn("读取转人工确认开关失败，降级为本地默认值 {}: error={}", defaultAiNeedConfirm, e.getMessage());
        }
        return defaultAiNeedConfirm;
    }

    /**
     * 读取「客服接入模式」总开关。
     * 配置中心存储规范值为 auto / manual；为兼容开关组件可能写入的 true/false/1/0 等写法也做归一。
     */
    private String loadReceptionModeFromConfigCenter() {
        try {
            Result<String> result = authFeignClient.getConfigValue(CommonConst.CONFIG_RECEPTION_MODE);
            if (result != null && result.getCode() == 200 && result.getData() != null && !result.getData().isBlank()) {
                String v = result.getData().trim().toLowerCase();
                if (CommonConst.RECEPTION_MODE_AUTO.equals(v)
                        || "true".equals(v) || "1".equals(v) || "yes".equals(v) || "on".equals(v)) {
                    return CommonConst.RECEPTION_MODE_AUTO;
                }
                if (CommonConst.RECEPTION_MODE_MANUAL.equals(v)
                        || "false".equals(v) || "0".equals(v) || "no".equals(v) || "off".equals(v)) {
                    return CommonConst.RECEPTION_MODE_MANUAL;
                }
            }
        } catch (Exception e) {
            log.warn("读取接入模式开关失败，降级为本地默认值 {}: error={}", defaultReceptionMode, e.getMessage());
        }
        return defaultReceptionMode;
    }
}
