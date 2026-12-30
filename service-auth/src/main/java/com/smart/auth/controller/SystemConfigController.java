package com.smart.auth.controller;

import com.smart.auth.entity.SystemConfig;
import com.smart.auth.service.SystemConfigService;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 系统配置控制器
 */
@RestController
@RequestMapping("/auth/config")
@RequiredArgsConstructor
public class SystemConfigController {

    private final SystemConfigService systemConfigService;

    /**
     * 分页查询配置列表
     */
    @GetMapping
    public Result<Map<String, Object>> listConfigs(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword) {
        return Result.success(systemConfigService.listConfigs(current, size, keyword));
    }

    /**
     * 根据Key获取配置值
     */
    @GetMapping("/{configKey}")
    public Result<String> getConfigValue(@PathVariable String configKey) {
        return Result.success(systemConfigService.getConfigValue(configKey));
    }

    /**
     * 新增或更新配置
     */
    @PostMapping
    public Result<SystemConfig> saveOrUpdateConfig(@RequestBody SystemConfig config) {
        return Result.success("配置保存成功", systemConfigService.saveOrUpdateConfig(config));
    }

    /**
     * 获取快捷回复列表
     *
     * @param keyword 关键词检索（命中标题/内容/标签），为空返回全部
     */
    @GetMapping("/quick-replies")
    public Result<List<Map<String, Object>>> getQuickReplies(
            @RequestParam(required = false) String keyword) {
        return Result.success(systemConfigService.getQuickReplies(keyword));
    }

    /**
     * 新增或更新一条话术（仅管理员）
     */
    @PostMapping("/quick-replies")
    public Result<Map<String, Object>> saveQuickReply(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody Map<String, Object> reply) {
        requireAdmin(role);
        return Result.success("话术保存成功", systemConfigService.saveQuickReply(reply));
    }

    /**
     * 删除一条话术（仅管理员）
     */
    @DeleteMapping("/quick-replies/{id}")
    public Result<Void> deleteQuickReply(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id) {
        requireAdmin(role);
        systemConfigService.deleteQuickReply(id);
        return Result.success("话术删除成功", null);
    }

    /**
     * 删除配置
     */
    @DeleteMapping("/{id}")
    public Result<Void> deleteConfig(@PathVariable Long id) {
        systemConfigService.removeById(id);
        return Result.success("配置删除成功", null);
    }

    /**
     * 话术库维护属管理员职责：网关已限制 /auth/config/** 配置写入，
     * 这里再做一次服务层兜底（防止绕过网关直连服务）。
     */
    private void requireAdmin(String role) {
        if (!"admin".equalsIgnoreCase(role)) {
            throw new com.smart.common.exception.BusinessException(403, "仅管理员可维护话术库");
        }
    }
}
