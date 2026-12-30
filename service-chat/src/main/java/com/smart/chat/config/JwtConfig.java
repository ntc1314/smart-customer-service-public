package com.smart.chat.config;

import com.smart.common.utils.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** WebSocket 服务使用与认证服务、网关相同的 JWT 密钥校验握手 Token。 */
@Configuration
public class JwtConfig {

    @Bean
    public JwtUtil jwtUtil(
            @Value("${security.jwt.secret}") String secret,
            @Value("${security.jwt.expiration:86400000}") long expiration) {
        return new JwtUtil(secret, expiration);
    }
}
