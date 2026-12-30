package com.smart.common.utils;

import com.smart.common.exception.BusinessException;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SecureDigestAlgorithm;
import lombok.extern.slf4j.Slf4j;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.HashMap;

/**
 * JWT 工具类
 */
@Slf4j
public class JwtUtil {

    /**
     * 签名算法
     */
    private static final SecureDigestAlgorithm<SecretKey, SecretKey> ALGORITHM = Jwts.SIG.HS256;

    private final SecretKey key;
    private final long expiration;

    public JwtUtil(String secret, long expiration) {
        log.info("JwtUtil initialized with secret length: {}", secret.length());
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expiration = expiration;
    }

    /**
     * 生成 JWT Token
     *
     * @param subject   主题（通常是用户ID或用户名）
     * @param claims    自定义声明
     * @return JWT Token
     */
    public String generateToken(String subject, Map<String, Object> claims) {
        Date now = new Date();
        Date expirationDate = new Date(now.getTime() + expiration);

        JwtBuilder builder = Jwts.builder();

        // 先设置自定义claims，然后设置标准claims（subject、issuedAt、expiration）
        // 这样可以避免claims()方法覆盖subject
        if (claims != null && !claims.isEmpty()) {
            builder.claims(claims);
        }

        builder.subject(subject)
                .issuedAt(now)
                .expiration(expirationDate)
                .signWith(key, ALGORITHM);

        return builder.compact();
    }

    /**
     * 生成 JWT Token（无自定义声明）
     *
     * @param subject 主题
     * @return JWT Token
     */
    public String generateToken(String subject) {
        return generateToken(subject, null);
    }

    /**
     * 解析 JWT Token
     *
     * @param token JWT Token
     * @return Claims
     */
    public Claims parseToken(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (ExpiredJwtException e) {
            log.warn("JWT Token 已过期: {}", e.getMessage());
            throw new BusinessException(401, "Token 已过期");
        } catch (UnsupportedJwtException e) {
            log.warn("不支持的 JWT Token: {}", e.getMessage());
            throw new BusinessException(401, "不支持的 Token");
        } catch (MalformedJwtException e) {
            log.warn("JWT Token 格式错误: {}", e.getMessage());
            throw new BusinessException(401, "Token 格式错误");
        } catch (SecurityException e) {
            log.warn("JWT Token 签名验证失败: {}", e.getMessage());
            throw new BusinessException(401, "Token 签名验证失败");
        } catch (IllegalArgumentException e) {
            log.warn("JWT Token 为空: {}", e.getMessage());
            throw new BusinessException(401, "Token 不能为空");
        }
    }

    /**
     * 验证 JWT Token 是否有效
     *
     * @param token JWT Token
     * @return 是否有效
     */
    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 从 Token 中获取用户名（subject）
     *
     * @param token JWT Token
     * @return 用户名
     */
    public String getUsernameFromToken(String token) {
        Claims claims = parseToken(token);
        return claims.getSubject();
    }

    /**
     * 从 Token 中获取指定 claim
     *
     * @param token    JWT Token
     * @param claimKey claim 键
     * @param <T>      返回类型
     * @return claim 值
     */
    public <T> T getClaimFromToken(String token, String claimKey) {
        Claims claims = parseToken(token);
        return (T) claims.get(claimKey);
    }

    /**
     * 判断 Token 是否过期
     *
     * @param token JWT Token
     * @return 是否过期
     */
    public boolean isTokenExpired(String token) {
        try {
            Claims claims = parseToken(token);
            return claims.getExpiration().before(new Date());
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * 刷新 Token
     *
     * @param token 旧 Token
     * @return 新 Token
     */
    public String refreshToken(String token) {
        try {
            Claims claims = parseToken(token);
            Map<String, Object> refreshedClaims = new HashMap<>(claims);
            refreshedClaims.remove(Claims.SUBJECT);
            refreshedClaims.remove(Claims.ISSUED_AT);
            refreshedClaims.remove(Claims.EXPIRATION);
            return generateToken(claims.getSubject(), refreshedClaims);
        } catch (Exception e) {
            throw new BusinessException(401, "Token 无法刷新");
        }
    }
}
