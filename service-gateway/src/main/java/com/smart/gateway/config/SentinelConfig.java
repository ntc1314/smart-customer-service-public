package com.smart.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.GatewayCallbackManager;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.server.ServerResponse;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sentinel 网关规则配置（对应进度清单 #4 Gateway 熔断规则 DegradeRule）
 *
 * 之前只有 block-handler 空壳、没有任何实际规则。此处补齐：
 *  1) 网关限流 FlowRule：按 route id 维度做 QPS 限流（GatewayFlowRule）
 *  2) 熔断 DegradeRule：AI 服务慢调用比例熔断 + 聊天服务异常比例熔断
 * 规则以代码方式 loadRules 注册，不依赖 Sentinel 控制台（控制台 8858 未部署也能生效）。
 */
@Configuration
public class SentinelConfig {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @PostConstruct
    public void init() {
        // 1) 自定义限流/熔断统一异常返回 429
        GatewayCallbackManager.setBlockHandler((exchange, ex) -> {
            Map<String, Object> result = new HashMap<>();
            result.put("code", 429);
            result.put("message", "请求过于频繁或服务暂不可用，请稍后再试");
            result.put("data", null);

            try {
                return ServerResponse.status(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(BodyInserters.fromValue(objectMapper.writeValueAsString(result)));
            } catch (JsonProcessingException e) {
                return ServerResponse.status(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.TEXT_PLAIN)
                        .body(BodyInserters.fromValue("请求过于频繁或服务暂不可用，请稍后再试"));
            }
        });

        // 2) 加载网关限流规则
        initGatewayFlowRules();
        // 3) 加载熔断规则
        initDegradeRules();
    }

    /**
     * 网关限流：资源名即 gateway route id（RESOURCE_MODE_ROUTE_ID 默认值）。
     * QPS 阈值参考压测基线（AI 对话目标 50 QPS）与各服务承载做差异化配置。
     */
    private void initGatewayFlowRules() {
        // GatewayRuleManager.loadRules 接收 Set<GatewayFlowRule>
        Set<GatewayFlowRule> rules = new HashSet<>();
        rules.add(new GatewayFlowRule("service-ai").setCount(50).setIntervalSec(1));
        rules.add(new GatewayFlowRule("service-chat").setCount(100).setIntervalSec(1));
        rules.add(new GatewayFlowRule("service-customer").setCount(80).setIntervalSec(1));
        rules.add(new GatewayFlowRule("service-staff").setCount(60).setIntervalSec(1));
        rules.add(new GatewayFlowRule("service-workorder").setCount(60).setIntervalSec(1));
        rules.add(new GatewayFlowRule("service-auth").setCount(30).setIntervalSec(1));
        rules.add(new GatewayFlowRule("service-chat-websocket").setCount(200).setIntervalSec(1));
        GatewayRuleManager.loadRules(rules);
    }

    /**
     * 熔断规则：
     *  - AI 服务：慢调用比例熔断（RT > 2000ms 且慢调用比例 > 0.5，触发后熔断 10s）
     *  - 聊天服务：异常比例熔断（异常比例 > 0.5，触发后熔断 10s）
     *  minRequestAmount=5 防止低流量误熔断；statIntervalMs=10000 统计窗口 10s。
     */
    private void initDegradeRules() {
        List<DegradeRule> rules = new ArrayList<>();

        DegradeRule aiSlow = new DegradeRule("service-ai")
                .setGrade(RuleConstant.DEGRADE_GRADE_RT)
                .setCount(2000)                 // 慢调用阈值 RT(ms)
                .setTimeWindow(10)              // 熔断时长(s)
                .setMinRequestAmount(5)
                .setStatIntervalMs(10000)
                .setSlowRatioThreshold(0.5);    // 慢调用比例阈值

        DegradeRule chatError = new DegradeRule("service-chat")
                .setGrade(RuleConstant.DEGRADE_GRADE_EXCEPTION_RATIO)
                .setCount(0.5)                  // 异常比例阈值
                .setTimeWindow(10)
                .setMinRequestAmount(5)
                .setStatIntervalMs(10000);

        rules.add(aiSlow);
        rules.add(chatError);
        DegradeRuleManager.loadRules(rules);
    }
}
