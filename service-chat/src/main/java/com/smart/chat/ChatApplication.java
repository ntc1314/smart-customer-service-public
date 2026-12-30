package com.smart.chat;

import jakarta.annotation.PostConstruct;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

/**
 * 在线对话微服务启动类
 */
@SpringBootApplication(scanBasePackages = {"com.smart.chat", "com.smart.common"})
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.smart.chat.feign")
@EnableScheduling
// proxyTargetClass=true 强制 CGLib 代理：ChatWebSocketHandler 继承的是
// TextWebSocketHandler（具体类）且带 @Async，JDK 动态代理只能实现接口，
// 会导致 WebSocketConfig 按具体类注入失败
@EnableAsync(proxyTargetClass = true)
@MapperScan("com.smart.chat.mapper")
public class ChatApplication {

    /**
     * 强制 JVM 时区为北京时间，确保 LocalDateTime.now() 写入数据库的是 +0800 而非 UTC。
     * 否则所有时间字段会差 8 小时（如 17:05 被存为 09:05）。
     */
    @PostConstruct
    void started() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
    }

    public static void main(String[] args) {
        SpringApplication.run(ChatApplication.class, args);
    }
}