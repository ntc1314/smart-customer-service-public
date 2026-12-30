package com.smart.auth.controller;

import com.smart.auth.entity.SysUser;
import com.smart.auth.feign.CustomerProfileFeignClient;
import com.smart.auth.service.SysUserService;
import com.smart.common.vo.Result;

import com.smart.common.exception.BusinessException;
import com.smart.common.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpHeaders;

import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.UUID;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import java.security.SecureRandom;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/**
 * 认证控制器
 */
@Slf4j
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final SysUserService sysUserService;
    private final JwtUtil jwtUtil;
    private final StringRedisTemplate stringRedisTemplate;
    private final CustomerProfileFeignClient customerProfileFeignClient;

    private static final String TOKEN_BLACKLIST_PREFIX = "token:blacklist:";

    /** 图形验证码 Redis 前缀 */
    private static final String CAPTCHA_PREFIX = "auth:captcha:";
    /** 图形验证码有效期（秒） */
    private static final long CAPTCHA_TTL_SECONDS = 300;
    /** 找回密码模拟验证码 Redis 前缀 */
    private static final String FORGOT_PWD_CODE_PREFIX = "auth:forgot-pwd-code:";
    /** 找回密码模拟验证码有效期（秒） */
    private static final long FORGOT_PWD_CODE_TTL_SECONDS = 300;
    /** 验证码字符集（去除易混淆的 0/O/1/I/l） */
    private static final String CAPTCHA_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom CAPTCHA_RANDOM = new SecureRandom();

    /**
     * 用户登录
     */
    @PostMapping("/login")
    public Result<Map<String, Object>> login(@Valid @RequestBody LoginRequest request) {
        Map<String, Object> result = sysUserService.login(request.getUsername(), request.getPassword());
        return Result.success("登录成功", result);
    }

    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String token = extractToken(authorization);
        blacklistToken(token);
        return Result.success("Logout successful", null);
    }

    @GetMapping("/user-info")
    public Result<SysUser> getCurrentUser(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        SysUser user = sysUserService.getById(getUserId(authorization));
        if (user == null) {
            throw new BusinessException(401, "User does not exist");
        }
        user.setPassword(null);
        return Result.success(user);
    }

    @PostMapping("/refresh")
    public Result<Map<String, String>> refreshToken(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String oldToken = extractToken(authorization);
        String newToken = jwtUtil.refreshToken(oldToken);
        // 刷新后旧 Token 立即失效，避免同一账号存在无限期并行会话。
        blacklistToken(oldToken);
        return Result.success(Map.of("token", newToken, "tokenType", "Bearer"));
    }

    private void blacklistToken(String token) {
        Claims claims = jwtUtil.parseToken(token);
        if (claims.getExpiration() == null) return;
        long ttlSeconds = (claims.getExpiration().getTime() - System.currentTimeMillis()) / 1000;
        if (ttlSeconds > 0) {
            stringRedisTemplate.opsForValue().set(TOKEN_BLACKLIST_PREFIX + token, "1", ttlSeconds,
                    java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    private Long getUserId(String authorization) {
        Claims claims = jwtUtil.parseToken(extractToken(authorization));
        try {
            return Long.valueOf(claims.getSubject());
        } catch (NumberFormatException e) {
            throw new BusinessException(401, "Invalid token subject");
        }
    }

    private String extractToken(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new BusinessException(401, "Missing login token");
        }
        return authorization.substring(7).trim();
    }

    private void requireAdmin(String role) {
        if (!"admin".equalsIgnoreCase(role)) {
            throw new BusinessException(403, "仅管理员可执行此操作");
        }
    }

    /**
     * 用户注册
     */
    @PostMapping("/register")
    public Result<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request) {
        SysUser user = new SysUser();
        user.setUsername(request.getUsername());
        user.setPassword(request.getPassword());
        user.setRealName(request.getRealName());
        user.setPhone(request.getPhone());
        user.setEmail(request.getEmail());
        // 公开注册只允许创建客户账号；客服与管理员账号必须由管理员在受保护接口创建。
        user.setRole("customer");

        sysUserService.register(user);
        try {
            Map<String, Object> profile = new HashMap<>();
            profile.put("id", user.getId());
            // V25 修复 customer 与 sys_user 脱钩：建档时回填 user_id（镜像 staff.userId）
            profile.put("userId", user.getId());
            profile.put("name", request.getRealName() == null ? request.getUsername() : request.getRealName());
            profile.put("phone", request.getPhone());
            profile.put("email", request.getEmail());
            profile.put("source", "self-register");
            Result<?> profileResult = customerProfileFeignClient.createProfile(profile);
            if (profileResult == null || (profileResult.getCode() != 200 && profileResult.getCode() != 0)) {
                throw new IllegalStateException("customer profile service rejected registration");
            }
        } catch (Exception error) {
            // 跨服务无法共享同一数据库事务，失败时补偿删除账号，避免半注册状态。
            sysUserService.removeById(user.getId());
            throw new BusinessException(503, "客户档案创建失败，请稍后重试");
        }
        return Result.success("注册成功", Map.of("userId", user.getId(), "role", user.getRole()));
    }

    /**
     * 获取用户列表（分页）
     */
    @GetMapping("/users")
    public Result<Map<String, Object>> listUsers(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String role) {
        return Result.success(sysUserService.listUsers(current, size, role));
    }

    /**
     * 根据ID获取用户详情
     */
    @GetMapping("/users/{id}")
    public Result<SysUser> getUserById(@PathVariable Long id) {
        SysUser user = sysUserService.getById(id);
        if (user != null) {
            user.setPassword(null);
        }
        return Result.success(user);
    }

    /**
     * 新增用户
     */
    @PostMapping("/users")
    public Result<SysUser> addUser(
            @RequestHeader(value = "X-User-Role", required = false) String currentRole,
            @Valid @RequestBody SysUser user) {
        requireAdmin(currentRole);
        // 防脱钩：客户账号必须走公开注册（/auth/register 注册时同步创建客户档案），
        // 管理员直建 customer 账号会形成"能登录但无档案"的脱钩账号。
        if ("customer".equalsIgnoreCase(user.getRole())) {
            throw new BusinessException(400, "客户账号请通过注册接口创建，管理员不能直接创建 customer 角色");
        }
        sysUserService.register(user);
        user.setPassword(null);
        return Result.success("新增用户成功", user);
    }

    /**
     * 更新用户信息
     */
    @PutMapping("/users/{id}")
    public Result<Void> updateUser(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) String currentUserId,
            @RequestHeader(value = "X-User-Role", required = false) String currentRole,
            @RequestBody SysUser user) {
        if (currentRole == null || (!"admin".equalsIgnoreCase(currentRole) && !"customer".equalsIgnoreCase(currentRole))) {
            throw new BusinessException(403, "无权修改用户资料");
        }
        if ("customer".equalsIgnoreCase(currentRole)
                && (currentUserId == null || !currentUserId.equals(String.valueOf(id)))) {
            throw new BusinessException(403, "无权修改其他用户资料");
        }
        user.setId(id);
        // 密码置空，避免被覆盖
        user.setPassword(null);
        // 客户只能修改个人展示资料，禁止通过请求体提升角色或启用被禁用账号。
        if ("customer".equalsIgnoreCase(currentRole)) {
            user.setRole(null);
            user.setStatus(null);
            user.setUsername(null);
        }
        sysUserService.updateById(user);
        return Result.success("更新用户成功", null);
    }

    /**
     * 删除用户
     */
    @DeleteMapping("/users/{id}")
    public Result<Void> deleteUser(
            @RequestHeader(value = "X-User-Role", required = false) String currentRole,
            @PathVariable Long id) {
        requireAdmin(currentRole);
        sysUserService.removeById(id);
        return Result.success("删除用户成功", null);
    }

    /**
     * 修改密码
     */
    @PutMapping("/users/{id}/password")
    public Result<Void> changePassword(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) String currentUserId,
            @RequestHeader(value = "X-User-Role", required = false) String currentRole,
            @Valid @RequestBody ChangePasswordRequest request) {
        if (!"admin".equalsIgnoreCase(currentRole)
                && (currentUserId == null || !currentUserId.equals(String.valueOf(id)))) {
            throw new BusinessException(403, "无权修改其他用户密码");
        }
        sysUserService.changePassword(id, request.getOldPassword(), request.getNewPassword());
        return Result.success("密码修改成功", null);
    }

    /**
     * 管理员重置用户密码（无需旧密码，仅 admin 可调用）。
     * 用于客服/客户忘记密码或管理员代设登录密码的场景。
     */
    @PutMapping("/users/{id}/password/reset")
    public Result<String> resetPasswordByAdmin(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Role", required = false) String currentRole) {
        requireAdmin(currentRole);
        String tempPassword = sysUserService.resetPasswordByAdmin(id);
        return Result.success("密码重置成功，请妥善保管临时密码并告知用户", tempPassword);
    }

    /**
     * 生成图形验证码（匿名可访问，供忘记密码流程使用）。
     */
    @GetMapping("/captcha")
    public Result<Map<String, Object>> captcha() {
        String code = generateCaptchaCode();
        String captchaKey = UUID.randomUUID().toString().replace("-", "");
        stringRedisTemplate.opsForValue().set(CAPTCHA_PREFIX + captchaKey, code, CAPTCHA_TTL_SECONDS, TimeUnit.SECONDS);
        return Result.success(Map.of("captchaKey", captchaKey, "captchaImage", generateCaptchaImage(code)));
    }

    /** 发送找回密码模拟验证码（校验账号资料后写入 Redis，仅演示用，不会真的发短信/邮件）。 */
    @PostMapping("/forgot-password/code")
    public Result<Map<String, Object>> sendForgotPasswordCode(@Valid @RequestBody ForgotPasswordCodeRequest request) {
        SysUser user = sysUserService.getByUsername(request.getUsername());
        if (user == null || !Objects.equals(user.getPhone(), request.getPhone())
                || !Objects.equals(user.getEmail(), request.getEmail())) {
            throw new BusinessException(400, "账号、手机号或邮箱校验失败");
        }
        if (user.getRole() == null || !"customer".equalsIgnoreCase(user.getRole())) {
            throw new BusinessException(403, "该账号类型不支持自助重置密码");
        }
        // 演示环境固定验证码，避免集成真实短信/邮件服务；生产环境应接入真实通道并隐藏 code。
        String code = "123456";
        stringRedisTemplate.opsForValue().set(FORGOT_PWD_CODE_PREFIX + request.getUsername(), code,
                FORGOT_PWD_CODE_TTL_SECONDS, TimeUnit.SECONDS);
        log.info("模拟发送找回密码验证码: username={}, phone={}, email={}, code={}",
                request.getUsername(), request.getPhone(), request.getEmail(), code);
        return Result.success("验证码已发送", Map.of("mockCode", code, "expireSeconds", FORGOT_PWD_CODE_TTL_SECONDS));
    }

    /** 未登录用户通过账号资料 + 模拟验证码核验后重置密码。 */
    @PostMapping("/forgot-password")
    public Result<Void> forgotPassword(@Valid @RequestBody ResetPasswordRequest request) {
        String cachedCode = stringRedisTemplate.opsForValue().get(FORGOT_PWD_CODE_PREFIX + request.getUsername());
        if (cachedCode == null || !cachedCode.equals(request.getVerifyCode())) {
            throw new BusinessException(400, "验证码错误或已过期");
        }
        stringRedisTemplate.delete(FORGOT_PWD_CODE_PREFIX + request.getUsername());
        sysUserService.resetPassword(request.getUsername(), request.getPhone(), request.getEmail(), request.getNewPassword());
        return Result.success("密码重置成功，请使用新密码登录", null);
    }

    private String generateCaptchaCode() {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            sb.append(CAPTCHA_CHARS.charAt(CAPTCHA_RANDOM.nextInt(CAPTCHA_CHARS.length())));
        }
        return sb.toString();
    }

    private String generateCaptchaImage(String code) {
        int width = 120;
        int height = 40;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(245, 248, 251));
            g.fillRect(0, 0, width, height);
            for (int i = 0; i < 5; i++) {
                g.setColor(randomLightColor());
                g.drawLine(CAPTCHA_RANDOM.nextInt(width), CAPTCHA_RANDOM.nextInt(height),
                        CAPTCHA_RANDOM.nextInt(width), CAPTCHA_RANDOM.nextInt(height));
            }
            for (int i = 0; i < 40; i++) {
                g.setColor(randomDarkColor());
                g.fillRect(CAPTCHA_RANDOM.nextInt(width), CAPTCHA_RANDOM.nextInt(height), 1, 1);
            }
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
            for (int i = 0; i < code.length(); i++) {
                g.setColor(randomDarkColor());
                g.drawString(String.valueOf(code.charAt(i)), 16 + i * 24, 29 + CAPTCHA_RANDOM.nextInt(7) - 3);
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "png", baos);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            throw new BusinessException(500, "验证码图片生成失败");
        } finally {
            g.dispose();
        }
    }

    private Color randomLightColor() {
        return new Color(180 + CAPTCHA_RANDOM.nextInt(70), 180 + CAPTCHA_RANDOM.nextInt(70), 180 + CAPTCHA_RANDOM.nextInt(70));
    }

    private Color randomDarkColor() {
        return new Color(30 + CAPTCHA_RANDOM.nextInt(80), 30 + CAPTCHA_RANDOM.nextInt(80), 30 + CAPTCHA_RANDOM.nextInt(80));
    }

    /**
     * 更新用户状态
     */
    @PutMapping("/users/{id}/status")
    public Result<Void> updateStatus(
            @RequestHeader(value = "X-User-Role", required = false) String currentRole,
            @PathVariable Long id, @RequestParam Integer status) {
        // 网关已限制外部调用为管理员；客服微服务也会通过 Feign 同步禁用账号，保留内部调用兼容性。
        sysUserService.updateStatus(id, status);
        return Result.success("状态更新成功", null);
    }

    // ========== 内部请求类 ==========

    @Data
    public static class LoginRequest {
        @NotBlank(message = "用户名不能为空")
        @Size(max = 20, message = "用户名长度不能超过 20 个字符")
        private String username;
        @NotBlank(message = "密码不能为空")
        private String password;
    }

    @Data
    public static class RegisterRequest {
        @NotBlank(message = "用户名不能为空")
        @Size(max = 20, message = "用户名长度不能超过 20 个字符")
        private String username;
        @NotBlank(message = "密码不能为空")
        private String password;
        private String realName;
        private String phone;
        private String email;
        private String role;
    }

    @Data
    public static class ChangePasswordRequest {
        @NotBlank(message = "旧密码不能为空")
        private String oldPassword;
        @NotBlank(message = "新密码不能为空")
        private String newPassword;
    }

    @Data
    public static class ForgotPasswordCodeRequest {
        @NotBlank(message = "用户名不能为空")
        private String username;
        @NotBlank(message = "手机号不能为空")
        private String phone;
        @NotBlank(message = "邮箱不能为空")
        private String email;
    }

    @Data
    public static class ResetPasswordRequest {
        @NotBlank(message = "用户名不能为空")
        private String username;
        @NotBlank(message = "手机号不能为空")
        private String phone;
        @NotBlank(message = "邮箱不能为空")
        private String email;
        @NotBlank(message = "新密码不能为空")
        private String newPassword;
        @NotBlank(message = "验证码不能为空")
        private String verifyCode;
    }
}
