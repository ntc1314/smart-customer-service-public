package com.smart.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Gateway JWT authentication, revocation, and role authorization. */
@Component
public class JwtAuthGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthGlobalFilter.class);
    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ROLE_ADMIN = "admin";
    private static final String ROLE_STAFF = "staff";
    private static final String ROLE_CUSTOMER = "customer";
    private static final String TOKEN_BLACKLIST_PREFIX = "token:blacklist:";
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String USER_ROLE_HEADER = "X-User-Role";

    private final GatewayJwtUtil gatewayJwtUtil;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ReactiveStringRedisTemplate redisTemplate;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    /**
     * 黑名单查询失败时的策略：false = fail-open（放行，可用性优先，默认）；
     * true = fail-close（拒绝，安全优先）。可用 security.jwt.blacklist-fail-close 切换（建议-9）。
     */
    private final boolean blacklistFailClose;

    private static final String[] WHITE_LIST = {
            "/auth/login",
            "/auth/register",
            "/auth/forgot-password",
            "/auth/forgot-password/code",
            "/auth/captcha",
            // 只放行健康探针本身：原 "/actuator/**" 过宽，一旦 management.endpoints 暴露更多端点
            // 就会连带匿名开放（代码评审报告 建议-10）
            "/actuator/health",
            // 聊天图片：文件名由服务端生成 UUID，不可猜测，故允许匿名访问，
            // 否则浏览器 <img> 请求不带 Authorization 头会被网关拦截导致图片无法显示。
            "/chat/uploads/**"
    };

    /**
     * 仅供服务间调用的内部接口：外部请求（经网关）一律拒绝。
     * 服务间 Feign 调用是直连业务服务、不经网关，因此不受影响（代码评审报告 建议-6/14）。
     *
     * <p>为什么放在网关而不是 Controller 加角色校验：这些接口的调用方是 Feign，
     * 直连时不携带 {@code X-User-Role} 头，在 Controller 层加 {@code requireAdmin} 会直接打断
     * "客服禁用账号""绩效回写"等既有功能。网关拦截只作用于外部请求，是最小侵入的纵深防御。</p>
     */
    private static final String[] INTERNAL_ONLY_PATHS = {
            // 会话计数增减：chat 服务 Feign 调用（StaffFeignClient），前端无此入口
            "/staff/*/session-count/**",
            // 客服绩效指标回写：chat 服务 Feign 调用（StaffFeignClient:32），前端无此入口。
            // 不会误伤前端的 GET /staff/performance/stats|export（段数不同，Ant 匹配不中）
            "/staff/*/performance",
            // 账号启停：staff 服务 Feign 调用（AuthFeignClient:18）同步禁用账号，外部不可达
            "/auth/users/*/status"
    };

    private static class RoleRule {
        private final String method;
        private final String pathPattern;
        private final Set<String> allowedRoles;

        RoleRule(String method, String pathPattern, Set<String> allowedRoles) {
            this.method = method;
            this.pathPattern = pathPattern;
            this.allowedRoles = allowedRoles;
        }

        static RoleRule of(String method, String pathPattern, String... roles) {
            return new RoleRule(method, pathPattern, Set.of(roles));
        }

        String method() {
            return method;
        }

        String pathPattern() {
            return pathPattern;
        }

        Set<String> allowedRoles() {
            return allowedRoles;
        }
    }

    private static final List<RoleRule> ROLE_RULES = List.of(
            // 具体删除规则必须先于 DELETE /**，否则历史会话/消息删除会被管理员兜底规则拦截。
            RoleRule.of("DELETE", "/chat/session/*", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("DELETE", "/chat/message/*", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("DELETE", "/**", ROLE_ADMIN),
            // 用户自助修改资料/密码必须先于 /auth/users/** 管理员兜底规则匹配。
            RoleRule.of("PUT", "/auth/users/*/password", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("PUT", "/auth/users/*", ROLE_ADMIN, ROLE_CUSTOMER),
            // 只有管理员可以创建后台账号，避免客户利用通用 /auth/** 规则提权。
            RoleRule.of("POST", "/auth/users", ROLE_ADMIN),
            // 查询单个用户资料对全体登录用户开放（如工单详情显示处理人账号）。
            // 必须排在 /auth/users/** 管理员兜底规则之前。
            RoleRule.of("GET", "/auth/users/*", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of(null, "/auth/users/**", ROLE_ADMIN),
            RoleRule.of("PUT", "/staff/*/online-status", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("POST", "/staff", ROLE_ADMIN),
            RoleRule.of("PUT", "/staff/*", ROLE_ADMIN),
            RoleRule.of("PUT", "/staff/*/status", ROLE_ADMIN),
            // 绩效回写真实路径是 POST /staff/{id}/performance（原写 /staff/performance/** 匹配不到，
            // 会落到兜底规则对 staff 开放）。该接口实为 chat 服务 Feign 专用，外部已由
            // INTERNAL_ONLY_PATHS 拦截，此处保留 admin 兜底以防内网直调。
            RoleRule.of("POST", "/staff/*/performance", ROLE_ADMIN),
            RoleRule.of("PUT", "/staff/performance/**", ROLE_ADMIN),
            // 知识库：客服可查看/新增草稿/编辑草稿/提交审核；审核通过与驳回仅管理员（落到下方兜底 ADMIN 规则）
            RoleRule.of("GET", "/ai/knowledge/**", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("POST", "/ai/knowledge", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("PUT", "/ai/knowledge", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("POST", "/ai/knowledge/*/submit-review", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("GET", "/ai/knowledge/**", ROLE_ADMIN),
            RoleRule.of("POST", "/ai/knowledge/**", ROLE_ADMIN),
            RoleRule.of("PUT", "/ai/knowledge/**", ROLE_ADMIN),
            RoleRule.of("PATCH", "/ai/knowledge/**", ROLE_ADMIN),
            // 模型摘要（当前用的是哪个模型）对全体登录用户开放，供客户端聊天页展示。
            // 必须排在 /ai/config/** 之前，否则会被管理员规则拦掉。
            RoleRule.of("GET", "/ai/config/summary", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            // AI 运行时配置（改 api-key / 切换模式）仅管理员，落在兜底规则前
            RoleRule.of(null, "/ai/config/**", ROLE_ADMIN),
            RoleRule.of("GET", "/auth/config/quick-replies", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of("GET", "/auth/config/**", ROLE_ADMIN),
            RoleRule.of("POST", "/auth/config/**", ROLE_ADMIN),
            RoleRule.of(null, "/auth/**", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/chat/session", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/chat/message", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/chat/feedback", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            // #10 下班留言：非服务时间客户需要能提交留言（管理员/客服在后台处理）
            RoleRule.of("POST", "/chat/offline-message", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/workorder", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/customer", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("GET", "/customer/*", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("PUT", "/customer/*", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            // 客户可关闭 / 转人工 / 取消排队自己的会话，归属由 ChatController.checkSessionOwnership 校验
            RoleRule.of("PUT", "/chat/session/*/close", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("PUT", "/chat/session/*/transfer-human", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/chat/session/*/queue/cancel", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("PUT", "/chat/message/*/recall", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            // 消息已读上报：客户与客服都要能标记自己收到的消息为已读。
            // 注意必须显式列出 CUSTOMER——否则会落到下方 /chat/** 的 admin+staff 兜底规则，
            // 导致客户侧标记已读返回 403（角色由网关从 token 注入，前端无法自报）。
            RoleRule.of("POST", "/chat/message/*/read", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("PUT", "/workorder/*/close", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("PUT", "/workorder/*/reopen", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/workorder/*/message", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("POST", "/ai/chat", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("GET", "/workorder/notifications/**", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("PUT", "/workorder/notifications/**", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("GET", "/workorder/**", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of("GET", "/chat/**", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of(null, "/ws/**", ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER),
            RoleRule.of(null, "/staff/**", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of(null, "/workorder/**", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of(null, "/customer/**", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of(null, "/chat/**", ROLE_ADMIN, ROLE_STAFF),
            RoleRule.of(null, "/ai/**", ROLE_ADMIN, ROLE_STAFF)
    );

    public JwtAuthGlobalFilter(
            ReactiveStringRedisTemplate redisTemplate,
            @Value("${security.jwt.secret}") String jwtSecret,
            @Value("${security.jwt.blacklist-fail-close:false}") boolean blacklistFailClose) {
        this.redisTemplate = redisTemplate;
        this.gatewayJwtUtil = new GatewayJwtUtil(jwtSecret);
        this.blacklistFailClose = blacklistFailClose;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange,
                             org.springframework.cloud.gateway.filter.GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();

        if (request.getMethod() == HttpMethod.OPTIONS || isWhiteListed(path)) {
            return chain.filter(exchange);
        }

        boolean websocketPath = pathMatcher.match("/ws/**", path);
        String token = extractToken(request, websocketPath);
        if (token == null || token.isBlank()) {
            return unauthorizedResponse(exchange, "Missing authentication token");
        }

        log.info("网关接收到请求 - path: {}, 携带token: {}", path, token != null && !token.isBlank());

        final Claims claims;
        try {
            claims = gatewayJwtUtil.parseToken(token);
            log.info("Token验证成功 - subject: {}, role: {}", claims.getSubject(), claims.get("role"));
        } catch (Exception error) {
            log.warn("JWT validation failed: path={}, error={}", path, error.getMessage());
            return unauthorizedResponse(exchange, "Invalid or expired authentication token");
        }

        return redisTemplate.hasKey(TOKEN_BLACKLIST_PREFIX + token)
                .onErrorResume(error -> {
                    log.error("Token blacklist lookup failed, fail-{} (security.jwt.blacklist-fail-close={})",
                            blacklistFailClose ? "close" : "open", blacklistFailClose, error);
                    // 默认 fail-open（可用性优先）：Redis 不可用时放行，代价是"登出即刻失效"语义降级为
                    // "Redis 恢复后才失效"。置 security.jwt.blacklist-fail-close=true 可切为 fail-close
                    // （安全优先，Redis 故障期间拒绝所有请求）。代码评审报告 建议-9。
                    return Mono.just(blacklistFailClose);
                })
                .flatMap(blacklisted -> {
                    if (Boolean.TRUE.equals(blacklisted)) {
                        return unauthorizedResponse(exchange, "Token\u5df2\u5931\u6548");
                    }
                    return authorizeAndForward(exchange, chain, claims, path);
                });
    }

    private Mono<Void> authorizeAndForward(ServerWebExchange exchange,
                                           org.springframework.cloud.gateway.filter.GatewayFilterChain chain,
                                           Claims claims,
                                           String path) {
        try {
            String userId = claims.getSubject();
            String username = claims.get("username", String.class);
            String role = claims.get("role", String.class);
            String normalizedRole = role == null ? null : role.trim().toLowerCase();
            String method = exchange.getRequest().getMethod() == null
                    ? "" : exchange.getRequest().getMethod().name();

            if (!isAuthorized(method, path, normalizedRole)) {
                log.warn("Unauthorized role access: userId={}, role={}, method={}, path={}",
                        userId, normalizedRole, method, path);
                return forbiddenResponse(exchange, "Current role is not allowed to perform this operation");
            }

            // 内部接口不对外开放：即使角色校验通过也拒绝外部请求（服务间 Feign 直连不经网关）
            if (isInternalOnly(path)) {
                log.warn("拒绝外部访问内部接口: userId={}, role={}, path={}", userId, normalizedRole, path);
                return forbiddenResponse(exchange, "内部接口不对外开放");
            }

            ServerHttpRequest.Builder requestBuilder = exchange.getRequest().mutate()
                    .header(USER_ID_HEADER, userId);
            if (username != null) {
                requestBuilder.header("X-Username", username);
            }
            if (role != null) {
                requestBuilder.header(USER_ROLE_HEADER, role);
            }
            return chain.filter(exchange.mutate().request(requestBuilder.build()).build());
        } catch (Exception error) {
            log.warn("JWT validation failed: path={}, error={}", path, error.getMessage());
            return unauthorizedResponse(exchange, "Invalid or expired authentication token");
        }
    }

    private String extractToken(ServerHttpRequest request, boolean websocketPath) {
        String authHeader = request.getHeaders().getFirst(AUTHORIZATION_HEADER);
        if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
            return authHeader.substring(BEARER_PREFIX.length()).trim();
        }
        if (websocketPath) {
            // 子协议方案：前端 new WebSocket(url, ['jwt', token]) 让浏览器把 token 放入
            // Sec-WebSocket-Protocol 请求头（"jwt, <token>"），从而不进入 URL，
            // 避免被 nginx 访问日志记录（代码评审 建议-11）。
            // 第一段 "jwt" 为固定标识，第二段才是真正的 token。
            String subProto = request.getHeaders().getFirst("Sec-WebSocket-Protocol");
            if (subProto != null) {
                String[] parts = subProto.split(",");
                if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                    return parts[1].trim();
                }
            }
            // 兜底：URL query 参数（兼容旧前端 / 直接连网关 / 非浏览器客户端）
            return request.getQueryParams().getFirst("token");
        }
        return null;
    }

    private boolean isWhiteListed(String path) {
        for (String whitePath : WHITE_LIST) {
            if (pathMatcher.match(whitePath, path)) {
                return true;
            }
        }
        return false;
    }

    /** 是否为"仅供服务间调用"的内部接口路径（外部访问一律拒绝） */
    private boolean isInternalOnly(String path) {
        for (String internalPath : INTERNAL_ONLY_PATHS) {
            if (pathMatcher.match(internalPath, path)) {
                return true;
            }
        }
        return false;
    }

    private boolean isAuthorized(String method, String path, String role) {
        for (RoleRule rule : ROLE_RULES) {
            boolean methodMatches = rule.method() == null || rule.method().equalsIgnoreCase(method);
            if (methodMatches && pathMatcher.match(rule.pathPattern(), path)) {
                return role != null && rule.allowedRoles().contains(role);
            }
        }
        return false;
    }

    private Mono<Void> unauthorizedResponse(ServerWebExchange exchange, String message) {
        return writeJson(exchange, HttpStatus.UNAUTHORIZED, 401, message);
    }

    private Mono<Void> forbiddenResponse(ServerWebExchange exchange, String message) {
        return writeJson(exchange, HttpStatus.FORBIDDEN, 403, message);
    }

    private Mono<Void> writeJson(ServerWebExchange exchange, HttpStatus status, int code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> result = new HashMap<>();
        result.put("code", code);
        result.put("message", message);
        result.put("data", null);
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(result);
            DataBuffer buffer = response.bufferFactory().wrap(bytes);
            return response.writeWith(Mono.just(buffer));
        } catch (JsonProcessingException error) {
            byte[] bytes = ("{\"code\":" + code + ",\"message\":\"" + message + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
