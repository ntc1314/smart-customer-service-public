package com.smart.auth.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.auth.entity.SystemConfig;

import java.util.Map;

/**
 * 系统配置服务接口
 */
public interface SystemConfigService extends IService<SystemConfig> {

    /**
     * 根据Key获取配置值
     */
    String getConfigValue(String configKey);

    /**
     * 分页查询配置
     */
    Map<String, Object> listConfigs(long current, long size, String keyword);

    /**
     * 新增或更新配置
     */
    SystemConfig saveOrUpdateConfig(SystemConfig config);

    /**
     * 获取快捷回复列表（从系统配置 chat.quick_replies 读取）
     *
     * @param keyword 关键词，命中标题/内容/标签时过滤；为空返回全部
     */
    java.util.List<java.util.Map<String, Object>> getQuickReplies(String keyword);

    /**
     * 新增或更新一条快捷回复话术（id 为空视为新增）
     *
     * @return 保存后的话术（含分配的 id）
     */
    java.util.Map<String, Object> saveQuickReply(java.util.Map<String, Object> reply);

    /**
     * 删除一条快捷回复话术
     */
    void deleteQuickReply(Long id);
}
