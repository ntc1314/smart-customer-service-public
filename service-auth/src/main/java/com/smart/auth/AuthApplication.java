package com.smart.auth;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 认证微服务启动类
 */
@SpringBootApplication(scanBasePackages = {"com.smart.auth", "com.smart.common"})
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.smart.auth.feign")
@MapperScan("com.smart.auth.mapper")
public class AuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }
}
