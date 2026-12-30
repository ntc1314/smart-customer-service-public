package com.smart.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * 网关服务启动类
 *
 * 注意：网关是 WebFlux 响应式栈，CORS 必须用响应式 CorsWebFilter（本模块的 CorsConfig）。
 * common 里的 CorsConfig 是 servlet 版 CorsFilter，对网关无效且会与本模块同名 bean 冲突，
 * 故按类型排除，避免 ConflictingBeanDefinitionException 导致网关启动失败。
 * 7 个 servlet 服务仍正常扫描并使用 common 的 servlet 版 CorsConfig。
 *
 * 网关无数据库：common 通过 mybatis-plus 传递引入 spring-jdbc/HikariCP，
 * 会触发 DataSourceAutoConfiguration 因缺 spring.datasource.url 而启动失败，故显式排除。
 */
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
@ComponentScan(
        basePackages = {"com.smart.gateway", "com.smart.common"},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                value = com.smart.common.config.CorsConfig.class
        )
)
@EnableDiscoveryClient
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}