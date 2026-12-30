package com.smart.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/**
 * 跨域配置。
 *
 * <p>注意：当容器中存在 {@link CorsWebFilter} Bean 时，其优先级高于
 * {@code spring.cloud.gateway.globalcors}，因此这里的来源白名单必须与
 * application.yml 中的 {@code globalcors.allowed-origin-patterns} 使用同一份配置，
 * 否则会出现"两套配置互相矛盾、收紧意图被架空"的问题（代码评审报告 建议-1）。</p>
 */
@Configuration
public class CorsConfig {

    /**
     * 允许跨域的前端来源，与 application.yml 的 globalcors 保持单一来源。
     * 18000 = nginx HTTP 反代端口；18443 = nginx HTTPS 端口。
     */
    @Value("${cors.allowed-origin-patterns}")
    private String allowedOriginPatterns;

    @Bean
    public CorsWebFilter corsWebFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowCredentials(true);
        for (String origin : allowedOriginPatterns.split(",")) {
            if (!origin.isBlank()) {
                config.addAllowedOriginPattern(origin.trim());
            }
        }
        config.addAllowedHeader("*");
        config.addAllowedMethod("*");
        config.addExposedHeader("*");
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return new CorsWebFilter(source);
    }
}
