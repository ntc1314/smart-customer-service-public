package com.smart.workorder;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 工单管理微服务启动类
 * <p>@EnableScheduling：工单 SLA 超时扫描（WorkOrderSlaTask）。
 */
@SpringBootApplication(scanBasePackages = {"com.smart.workorder", "com.smart.common"})
@EnableDiscoveryClient
@EnableFeignClients
@EnableScheduling
@MapperScan({"com.smart.workorder.mapper", "com.smart.workorder.notify"})
public class WorkorderApplication {

    public static void main(String[] args) {
        SpringApplication.run(WorkorderApplication.class, args);
    }
}