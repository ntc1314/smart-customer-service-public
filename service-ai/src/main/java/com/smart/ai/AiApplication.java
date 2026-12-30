package com.smart.ai;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * AI智能客服微服务启动类
 */
@SpringBootApplication(scanBasePackages = {"com.smart.ai", "com.smart.common"})
@EnableDiscoveryClient
@EnableFeignClients
@MapperScan("com.smart.ai.mapper")
public class AiApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiApplication.class, args);
    }
}