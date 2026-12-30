package com.smart.common.config;

import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

/**
 * 全局 JSON 序列化配置：
 * 1. Long → 按数值大小决定是否转字符串（雪花 ID 保精度，分页/统计数值保持数字）
 * 2. 时区强制 Asia/Shanghai（防止 LocalDateTime 差 8 小时）
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jsonCustomizer() {
        return builder -> builder
                // 只注册包装类型 Long：原始 long（分页 current/size/total/pages、绩效统计数）保持 Jackson
                // 默认的数字输出。是否转为字符串交给 JsSafeLongSerializer 按数值大小判断（代码评审报告 建议-8）：
                // 雪花 ID（19 位，超 2^53）→ 字符串保精度；分页/统计等小数值 → 数字，前端可直接 === 比较。
                .serializerByType(Long.class, new JsSafeLongSerializer())
                .timeZone(TimeZone.getTimeZone("Asia/Shanghai"));
    }
}
