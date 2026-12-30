package com.smart.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 统一调度线程池（Day 15-20 收尾 · 修复 Week1+2 代码复查 #16）。
 * <p>Spring {@code @EnableScheduling} 默认使用单线程串行执行器，导致 chat/staff 内所有
 * {@code @Scheduled} 任务（dispatchWaitingQueue / processRetryQueue / reconcileCountsHourly /
 * cleanupClosedSessions / pushDashboard / SessionTimeoutService 等）挤在同一线程上串行，
 * 任一个阻塞（如 Feign 读超时）会拖停其余全部定时任务。
 * <p>此处提供名为 {@code taskScheduler} 的 {@link ThreadPoolTaskScheduler}，Spring 的
 * {@code @EnableScheduling} 会自动优先使用它；chat 与 staff 均扫描 {@code com.smart.common}，
 * 一份配置两个服务共用。
 */
@Configuration
public class SchedulingConfig {

    @Bean
    public ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        // I/O 型定时任务（Feign 调用、SQL 聚合）与清理类任务隔离，避免互相阻塞
        scheduler.setPoolSize(8);
        scheduler.setThreadNamePrefix("scs-sched-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        // 队列满时由调用方线程兜底执行，形成自然背压而非丢弃任务
        scheduler.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        scheduler.initialize();
        return scheduler;
    }
}
