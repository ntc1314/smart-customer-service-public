package com.smart.auth.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.auth.entity.SysUser;
import com.smart.auth.mapper.SysUserMapper;
import com.smart.auth.service.SysUserService;
import com.smart.auth.service.SystemConfigService;
import com.smart.auth.feign.CustomerProfileFeignClient;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import com.smart.common.utils.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 系统用户服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    private final JwtUtil jwtUtil;
    private final BCryptPasswordEncoder passwordEncoder;
    private final StringRedisTemplate stringRedisTemplate;
    private final SystemConfigService systemConfigService;

    /** 登录失败锁定开关配置键 */
    private static final String LOGIN_LOCK_ENABLED_KEY = "auth.login.lock.enabled";
    /** 开关值缓存（避免每次登录都查库），默认 30s */
    private volatile Boolean loginLockEnabledCache = null;
    private volatile long loginLockEnabledCacheAt = 0;
    private static final long LOGIN_LOCK_CACHE_MS = 30_000;

    /**
     * 是否开启「登录失败 N 次锁定账号」功能（由 system_config 表控制，默认开启）。
     * 读取带 30s 本地缓存，降低登录热路径对 DB 的压力。
     */
    private boolean isLoginLockEnabled() {
        long now = System.currentTimeMillis();
        Boolean cached = loginLockEnabledCache;
        if (cached != null && now - loginLockEnabledCacheAt < LOGIN_LOCK_CACHE_MS) {
            return cached;
        }
        synchronized (this) {
            if (loginLockEnabledCache != null && now - loginLockEnabledCacheAt < LOGIN_LOCK_CACHE_MS) {
                return loginLockEnabledCache;
            }
            String val = systemConfigService.getConfigValue(LOGIN_LOCK_ENABLED_KEY);
            // 配置缺失或不是明确的 "false" 都视为开启
            boolean enabled = !"false".equalsIgnoreCase(val);
            loginLockEnabledCache = enabled;
            loginLockEnabledCacheAt = now;
            return enabled;
        }
    }

    @Override
    public Map<String, Object> login(String username, String password) {
        // 检查账号是否被锁定（受开关控制）
        if (isLoginLockEnabled()) {
            String lockKey = CommonConst.LOGIN_LOCK_PREFIX + username;
            String locked = stringRedisTemplate.opsForValue().get(lockKey);
            if (locked != null) {
                Long ttl = stringRedisTemplate.getExpire(lockKey, TimeUnit.MINUTES);
                throw new BusinessException(423, "账号已被锁定，请" + (ttl != null ? ttl : 30) + "分钟后再试");
            }
        }

        // 查询用户
        SysUser user = getByUsername(username);
        if (user == null) {
            recordLoginFailure(username);
            throw new BusinessException(401, "用户名或密码错误");
        }

        // 校验状态
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BusinessException(403, "账号已被禁用，请联系管理员");
        }

        // 校验密码
        if (!passwordEncoder.matches(password, user.getPassword())) {
            recordLoginFailure(username);
            throw new BusinessException(401, "用户名或密码错误");
        }

        // 登录成功，清除失败计数
        String failKey = CommonConst.LOGIN_FAIL_COUNT_PREFIX + username;
        stringRedisTemplate.delete(failKey);

        // 生成 Token
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", user.getId());
        claims.put("username", user.getUsername());
        claims.put("role", user.getRole());
        String token = jwtUtil.generateToken(String.valueOf(user.getId()), claims);
        log.info("认证服务生成token - userId: {}, username: {}, role: {}, token长度: {}",
                 user.getId(), username, user.getRole(), token.length());

        // 返回结果
        Map<String, Object> result = new HashMap<>();
        result.put("token", token);
        result.put("tokenType", "Bearer");
        result.put("userId", user.getId());
        result.put("username", user.getUsername());
        result.put("realName", user.getRealName());
        result.put("role", user.getRole());
        // 方案B：返回是否强制下次登录修改密码（管理员重置后标记）
        result.put("mustChangePassword", user.getMustChangePassword() != null && user.getMustChangePassword() == 1);

        log.info("用户登录成功: username={}", username);
        return result;
    }

    /**
     * 记录登录失败，达到阈值则锁定
     */
    private void recordLoginFailure(String username) {
        // 锁定开关关闭时不计数、不锁定
        if (!isLoginLockEnabled()) {
            return;
        }
        String failKey = CommonConst.LOGIN_FAIL_COUNT_PREFIX + username;
        Long count = stringRedisTemplate.opsForValue().increment(failKey);
        // 首次失败设置过期时间
        if (count != null && count == 1) {
            stringRedisTemplate.expire(failKey, CommonConst.LOGIN_LOCK_MINUTES, TimeUnit.MINUTES);
        }
        // 达到最大失败次数，锁定账号
        if (count != null && count >= CommonConst.LOGIN_MAX_FAIL_COUNT) {
            String lockKey = CommonConst.LOGIN_LOCK_PREFIX + username;
            stringRedisTemplate.opsForValue().set(lockKey, "1",
                    CommonConst.LOGIN_LOCK_MINUTES, TimeUnit.MINUTES);
            stringRedisTemplate.delete(failKey);
            log.warn("用户登录失败达到上限，锁定30分钟: username={}", username);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean register(SysUser user) {
        // 检查用户名是否已存在
        SysUser existUser = getByUsername(user.getUsername());
        if (existUser != null) {
            throw new BusinessException("用户名已存在");
        }

        // 检查手机号是否已存在
        if (user.getPhone() != null && !user.getPhone().isEmpty()) {
            LambdaQueryWrapper<SysUser> phoneWrapper = new LambdaQueryWrapper<>();
            phoneWrapper.eq(SysUser::getPhone, user.getPhone());
            long phoneCount = this.count(phoneWrapper);
            if (phoneCount > 0) {
                throw new BusinessException("手机号已被注册");
            }
        }

        // 检查邮箱是否已存在
        if (user.getEmail() != null && !user.getEmail().isEmpty()) {
            LambdaQueryWrapper<SysUser> emailWrapper = new LambdaQueryWrapper<>();
            emailWrapper.eq(SysUser::getEmail, user.getEmail());
            long emailCount = this.count(emailWrapper);
            if (emailCount > 0) {
                throw new BusinessException("邮箱已被注册");
            }
        }

        // 加密密码
        user.setPassword(passwordEncoder.encode(user.getPassword()));

        // 设置默认值
        if (user.getStatus() == null) {
            user.setStatus(1);
        }
        // 角色白名单校验：仅允许 admin、staff、customer
        if (user.getRole() != null && !user.getRole().isEmpty()) {
            if (!java.util.List.of("admin", "staff", "customer").contains(user.getRole())) {
                throw new BusinessException(400, "非法角色值，仅支持 admin、staff、customer");
            }
        } else {
            user.setRole("customer");
        }

        boolean result = this.save(user);
        if (result) {
            log.info("用户注册成功: username={}", user.getUsername());
            // 注意：注册建档（含 user_id 回填与失败补偿）统一在 AuthController.register 完成，
            // 此处不再重复调用 customer 服务，避免双重建档。
        }
        return result;
    }

    @Override
    public SysUser getByUsername(String username) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUsername, username);
        return this.getOne(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean changePassword(Long userId, String oldPassword, String newPassword) {
        SysUser user = this.getById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new BusinessException("旧密码不正确");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        // 方案B：用户主动改密后清除"强制修改"标记
        user.setMustChangePassword(0);
        boolean result = this.updateById(user);
        if (result) {
            log.info("用户修改密码成功: userId={}", userId);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean resetPassword(String username, String phone, String email, String newPassword) {
        SysUser user = getByUsername(username);
        if (user == null || !java.util.Objects.equals(user.getPhone(), phone)
                || !java.util.Objects.equals(user.getEmail(), email)) {
            throw new BusinessException(400, "账号、手机号或邮箱校验失败");
        }
        // 仅允许客户通过自助找回密码，禁止绕过管理员重置 admin/staff 账号（严重-5 安全整改）。
        if (user.getRole() == null || !"customer".equalsIgnoreCase(user.getRole())) {
            throw new BusinessException(403, "该账号类型不支持自助重置密码，请联系管理员");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        boolean result = this.updateById(user);
        if (result) {
            stringRedisTemplate.delete(CommonConst.LOGIN_FAIL_COUNT_PREFIX + username);
            stringRedisTemplate.delete(CommonConst.LOGIN_LOCK_PREFIX + username);
            log.info("用户重置密码成功: username={}", username);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String resetPasswordByAdmin(Long userId) {
        SysUser user = this.getById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        // 方案B：生成随机临时密码并标记强制改密，用户下次登录须先修改密码
        String tempPassword = generateTempPassword();
        user.setPassword(passwordEncoder.encode(tempPassword));
        user.setMustChangePassword(1);
        boolean result = this.updateById(user);
        if (!result) {
            throw new BusinessException(500, "密码重置失败，请稍后重试");
        }
        // 重置成功后清除失败/锁定记录，避免用户换密码后仍被锁定
        stringRedisTemplate.delete(CommonConst.LOGIN_FAIL_COUNT_PREFIX + user.getUsername());
        stringRedisTemplate.delete(CommonConst.LOGIN_LOCK_PREFIX + user.getUsername());
        log.info("管理员重置密码: userId={}, username={}", userId, user.getUsername());
        return tempPassword;
    }

    /** 生成 8 位随机临时密码（大小写字母+数字，去除易混淆字符 0/O/1/I/l） */
    private String generateTempPassword() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateStatus(Long userId, Integer status) {
        SysUser user = this.getById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        user.setStatus(status);
        boolean result = this.updateById(user);
        if (result) {
            log.info("更新用户状态成功: userId={}, status={}", userId, status);
        }
        return result;
    }

    @Override
    public Map<String, Object> listUsers(long current, long size, String role) {
        Page<SysUser> page = new Page<>(current, size);
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();

        if (role != null && !role.isEmpty()) {
            wrapper.eq(SysUser::getRole, role);
        }
        wrapper.orderByDesc(SysUser::getCreateTime);

        // 排除密码字段
        wrapper.select(SysUser::getId, SysUser::getUsername, SysUser::getRealName,
                SysUser::getPhone, SysUser::getEmail, SysUser::getRole,
                SysUser::getStatus, SysUser::getCreateTime, SysUser::getUpdateTime);

        Page<SysUser> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }
}
