package com.smart.gateway.fallback;

import com.smart.common.feign.FallbackMetrics;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.factory.FallbackHeadersGatewayFilterFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.Map;

/**
 * 网关降级处理
 */

@Component
public class GatewayFallbackHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayFallbackHandler.class);

    private final ObjectMapper objectMapper = new ObjectMapper();

    public Mono<Void> fallback(ServerWebExchange exchange, Throwable cause) {
        FallbackMetrics.record("gateway", "GatewayFallbackHandler", cause);
        log.error("网关降级处理: path={}, error={}", exchange.getRequest().getPath(), cause.getMessage(), cause);

        Map<String, Object> result = new HashMap<>();
        result.put("code", 503);
        result.put("message", "服务暂时不可用，请稍后重试");
        result.put("data", null);

        try {
            String json = objectMapper.writeValueAsString(result);
            exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
            byte[] bytes = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            org.springframework.core.io.buffer.DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
            return exchange.getResponse().writeWith(Mono.just(buffer));
        } catch (JsonProcessingException e) {
            exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            byte[] bytes = "{\"code\":503,\"message\":\"服务暂时不可用\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            org.springframework.core.io.buffer.DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
            return exchange.getResponse().writeWith(Mono.just(buffer));
        }
    }
}