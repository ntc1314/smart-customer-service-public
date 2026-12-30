package com.smart.ai.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AI 运行时配置中敏感值（如 {@code llm.api-key}）的落库加解密。
 *
 * <p><b>为什么需要（代码评审报告 严重-3）：</b>原先 API Key 以明文写入 {@code db_ai.ai_config}，
 * 读取接口虽有掩码，但数据库本体是明文，任何能连上 MySQL 的人都能直接 SELECT 出真实密钥盗刷。</p>
 *
 * <p><b>设计要点：</b></p>
 * <ul>
 *   <li><b>对用户透明</b>：加密在保存时自动进行、解密在读取时自动进行，"AI 设置"页的
 *       粘贴/保存操作与页面掩码回显均无变化。</li>
 *   <li><b>向后兼容</b>：只有带 {@link #PREFIX} 前缀的值才被当作密文，历史明文数据可继续读取，
 *       无需刷库；下次保存时自然被加密。</li>
 *   <li><b>可降级</b>：未配置主密钥（本地开发）时退化为明文存储并告警，不影响功能。</li>
 *   <li><b>主密钥不进仓库</b>：由 {@code AI_CONFIG_ENC_KEY} 环境变量（即 {@code .env}）注入，
 *       并用 SHA-256 派生为固定长度的 AES-256 密钥。</li>
 * </ul>
 */
@Slf4j
@Component
public class AiConfigCipher {

    /** 密文标识前缀：只有带此前缀的值才被视为密文，历史明文值原样可用 */
    private static final String PREFIX = "enc:v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    /** GCM 推荐 12 字节 IV */
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    public AiConfigCipher(@Value("${ai.config.enc-key:}") String encKey) {
        if (encKey == null || encKey.trim().isEmpty()) {
            this.key = null;
            log.warn("未配置 ai.config.enc-key（环境变量 AI_CONFIG_ENC_KEY），" +
                    "AI 敏感配置将按明文落库。本地开发可接受，生产环境请务必配置。");
        } else {
            try {
                byte[] derived = MessageDigest.getInstance("SHA-256")
                        .digest(encKey.trim().getBytes(StandardCharsets.UTF_8));
                this.key = new SecretKeySpec(derived, "AES");
                log.info("AI 配置敏感值加解密已启用（AES-256-GCM）");
            } catch (Exception e) {
                throw new IllegalStateException("初始化 AI 配置加密主密钥失败", e);
            }
        }
    }

    /** 是否为需要加密存储的敏感键 */
    public boolean isSensitive(String configKey) {
        if (configKey == null) {
            return false;
        }
        String k = configKey.toLowerCase();
        return k.contains("api-key") || k.contains("apikey")
                || k.contains("secret") || k.contains("access-key");
    }

    /**
     * 加密敏感值。非敏感键、空值、未配置主密钥或已是密文时，原样返回。
     */
    public String encryptIfNeeded(String configKey, String value) {
        if (value == null || value.isEmpty() || !isSensitive(configKey) || key == null) {
            return value;
        }
        if (value.startsWith(PREFIX)) {
            // 已经是密文（例如前端回传了未变更的掩码/密文），避免二次加密
            return value;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] body = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + body.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(body, 0, combined, iv.length, body.length);
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            // 加密失败不能阻塞保存流程，退化为明文并告警
            log.error("AI 配置加密失败，将按明文存储: key={}", configKey, e);
            return value;
        }
    }

    /**
     * 解密。非密文（历史明文）或未配置主密钥时原样返回。
     * 解密结果只存在于服务端内存与掩码后的接口响应中，不会明文回显给前端。
     */
    public String decryptIfNeeded(String value) {
        if (value == null || !value.startsWith(PREFIX)) {
            return value;
        }
        if (key == null) {
            log.error("检测到加密存储的 AI 配置，但未配置 ai.config.enc-key，无法解密（该项将不可用）");
            return value;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(value.substring(PREFIX.length()));
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            byte[] body = new byte[combined.length - IV_LENGTH];
            System.arraycopy(combined, IV_LENGTH, body, 0, body.length);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(body), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("AI 配置解密失败（主密钥可能已变更，需在 AI 设置页重新填写该项）", e);
            return value;
        }
    }
}
