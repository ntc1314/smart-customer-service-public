package com.smart.chat.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 自定义 @Async 线程池，替换 Spring 默认的 SimpleAsyncTaskExecutor。
 * <p>
 * 默认执行器每次调用都新建线程，高并发（如 100 个客户同时提问）会创建数百线程并最终 OOM。
 * 这里用有界线程池隔离 LLM 阻塞调用，避免占满 Tomcat 工作线程。
 */
@Configuration
public class AsyncConfig implements AsyncConfigurer {

    private static final Logger log = LoggerFactory.getLogger(AsyncConfig.class);

    @Override
    public Executor getAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(50);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("async-chat-");
        // 队列满时由调用方线程执行，避免丢弃异步任务导致会话卡在等待态
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        // @Async 方法内未捕获异常默认会被吞没，这里统一记录并便于接告警
        return (ex, method, params) -> log.error("Async method {} failed: {}", method.getName(), ex.getMessage(), ex);
    }
}
