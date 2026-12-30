package com.smart.gateway.filter;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SecureDigestAlgorithm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

/**
 * 网关专用 JWT 工具类（不依赖 common 模块，避免 WebFlux 冲突）
 */

public class GatewayJwtUtil {

    private static final Logger log = LoggerFactory.getLogger(GatewayJwtUtil.class);

    private static final SecureDigestAlgorithm<SecretKey, SecretKey> ALGORITHM = Jwts.SIG.HS256;
    private final SecretKey key;

    public GatewayJwtUtil(String secret) {
        log.info("GatewayJwtUtil initialized with secret length: {}", secret.length());
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 解析 JWT Token
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * 验证 Token 是否有效
     */
    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (ExpiredJwtException e) {
            log.warn("JWT Token 已过期");
            return false;
        } catch (Exception e) {
            log.warn("JWT Token 无效: {}", e.getMessage());
            return false;
        }
    }
}
