package com.smart.common.feign;

import lombok.extern.slf4j.Slf4j;

/**
 * Feign 降级统一监控工具。
 * <p>
 * 每次 Feign 调用触发降级（熔断 / 实例不存在 / 超时）时调用 {@link #record(String, String, Throwable)}，
 * 产出带 {@code [FEIGN_FALLBACK]} 标记的结构化日志，配合集中日志栈（Loki + Grafana）可按服务 / 方法
 * 维度检索与告警；该标记即"降级特殊码"，便于与真实业务 5xx 区分。
 * <p>
 * 设计为无依赖、零副作用：监控组件或日志系统不可用时不影响主流程。
 */
@Slf4j
public final class FallbackMetrics {

    private FallbackMetrics() {
    }

    /**
     * 记录一次 Feign 降级事件。
     *
     * @param service 被调用方服务名（如 staff / ai / workorder）
     * @param client  Feign 客户端接口名（便于定位是哪个客户端的哪个方法）
     * @param cause   触发降级的根因（实例不存在 / 超时 / 熔断）
     */
    public static void record(String service, String client, Throwable cause) {
        String reason = cause == null ? "unknown"
                : cause.getClass().getSimpleName() + ": " + cause.getMessage();
        log.warn("[FEIGN_FALLBACK][service={}][client={}] 触发降级, cause={}", service, client, reason);
    }
}
