package com.smart.staff;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 客服管理微服务启动类
 */
@SpringBootApplication(scanBasePackages = {"com.smart.staff", "com.smart.common"})
@EnableDiscoveryClient
@EnableFeignClients
@MapperScan("com.smart.staff.mapper")
@EnableScheduling
public class StaffApplication {

    public static void main(String[] args) {
        SpringApplication.run(StaffApplication.class, args);
    }
}