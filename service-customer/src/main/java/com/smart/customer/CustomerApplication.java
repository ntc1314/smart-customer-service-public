package com.smart.customer;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 客户管理微服务启动类
 */
@SpringBootApplication(scanBasePackages = {"com.smart.customer", "com.smart.common"})
@EnableDiscoveryClient
@MapperScan("com.smart.customer.mapper")
public class CustomerApplication {

    public static void main(String[] args) {
        SpringApplication.run(CustomerApplication.class, args);
    }
}