package com.smart.chat.task;

import com.smart.chat.service.SessionQualityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 会话质检定时任务：周期性对最近结束的会话执行规则质检，
 * 保证管理员打开质检页时已有可复核的评分卡（无需手动触发）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SessionQualityTask {

    private final SessionQualityService sessionQualityService;

    /**
     * 每 10 分钟扫描一次，单次最多质检 10 个新结束的会话。
     */
    @Scheduled(fixedDelay = 600_000, initialDelay = 120_000)
    public void autoAnalyze() {
        try {
            sessionQualityService.analyzeRecent(10);
        } catch (Exception e) {
            // 定时任务异常不能中断调度线程
            log.error("会话质检定时任务异常: {}", e.getMessage(), e);
        }
    }
}
