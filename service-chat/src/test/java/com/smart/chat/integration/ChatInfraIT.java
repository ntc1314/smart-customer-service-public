package com.smart.chat.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testcontainers 集成测试（基础设施级冒烟）：
 * 拉起真实 MySQL + Redis 容器，@DynamicPropertySource 把 chat 服务的数据源与 Redis 指向容器，
 * 同时关闭 Nacos 注册发现与 Sentinel（避免容器外依赖），验证 chat 服务能在真实基础设施上完成 Spring 上下文装配。
 * 这证明 DAO/Redis 接线、配置加载、Bean 装配在接近生产的基础设施上是成立的；
 * 业务表由独立迁移脚本创建，本测试不依赖具体表数据，只验证"能连真实库启动"。
 *
 * 运行：mvn -pl service-chat -am test -Dtest=ChatInfraIT
 */
@Testcontainers
@SpringBootTest
class ChatInfraIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0.36"))
            .withDatabaseName("db_chat")
            .withUsername("root")
            .withPassword("root123");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.2"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        // 容器内不依赖 Nacos / Sentinel / Zipkin，关掉避免外部连接
        registry.add("spring.cloud.nacos.discovery.enabled", () -> "false");
        registry.add("spring.cloud.nacos.config.enabled", () -> "false");
        registry.add("spring.cloud.sentinel.enabled", () -> "false");
        registry.add("management.tracing.sampling.probability", () -> "0");
    }

    @Autowired
    ApplicationContext applicationContext;

    @Test
    void contextLoadsAgainstRealInfra() {
        // 上下文装配成功即代表：数据源/Redis 已连上真实容器，Bean 装配无遗漏
        assertThat(applicationContext).isNotNull();
        assertThat(applicationContext.containsBean("chatSessionServiceImpl")).isTrue();
    }
}
