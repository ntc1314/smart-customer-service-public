package com.smart.auth.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.auth.entity.SystemConfig;
import com.smart.auth.mapper.SystemConfigMapper;
import com.smart.auth.service.SystemConfigService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smart.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统配置服务实现
 */
@Slf4j
@Service
public class SystemConfigServiceImpl extends ServiceImpl<SystemConfigMapper, SystemConfig>
        implements SystemConfigService {

    @Override
    public String getConfigValue(String configKey) {
        LambdaQueryWrapper<SystemConfig> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SystemConfig::getConfigKey, configKey);
        SystemConfig config = this.getOne(wrapper);
        return config != null ? config.getConfigValue() : null;
    }

    @Override
    public Map<String, Object> listConfigs(long current, long size, String keyword) {
        Page<SystemConfig> page = new Page<>(current, size);
        LambdaQueryWrapper<SystemConfig> wrapper = new LambdaQueryWrapper<>();

        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(SystemConfig::getConfigKey, keyword)
                    .or().like(SystemConfig::getDescription, keyword));
        }

        wrapper.orderByAsc(SystemConfig::getConfigKey);
        Page<SystemConfig> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SystemConfig saveOrUpdateConfig(SystemConfig config) {
        if (!StringUtils.hasText(config.getConfigKey())) {
            throw new BusinessException("配置键不能为空");
        }
        if (!StringUtils.hasText(config.getConfigValue())) {
            throw new BusinessException("配置值不能为空");
        }

        // 查找已存在的配置
        LambdaQueryWrapper<SystemConfig> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SystemConfig::getConfigKey, config.getConfigKey());
        SystemConfig exist = this.getOne(wrapper);

        if (exist != null) {
            exist.setConfigValue(config.getConfigValue());
            exist.setDescription(config.getDescription());
            this.updateById(exist);
            log.info("更新系统配置: key={}", config.getConfigKey());
            return exist;
        } else {
            this.save(config);
            log.info("新增系统配置: key={}", config.getConfigKey());
            return config;
        }
    }

    @Override
    public List<Map<String, Object>> getQuickReplies(String keyword) {
        List<Map<String, Object>> all = readQuickReplies();
        if (!StringUtils.hasText(keyword)) {
            return all;
        }
        String kw = keyword.trim().toLowerCase();
        List<Map<String, Object>> hit = new ArrayList<>();
        for (Map<String, Object> reply : all) {
            // 命中标题 / 内容 / 标签任一即视为匹配，方便客服按场景词（如"退款"）检索
            if (contains(reply.get("title"), kw)
                    || contains(reply.get("content"), kw)
                    || contains(reply.get("tag"), kw)
                    || contains(reply.get("keywords"), kw)) {
                hit.add(reply);
            }
        }
        return hit;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveQuickReply(Map<String, Object> reply) {
        if (reply == null || !contains(reply.get("title"), "", true)) {
            throw new BusinessException("话术标题不能为空");
        }
        Object content = reply.get("content");
        if (content == null || !StringUtils.hasText(content.toString())) {
            throw new BusinessException("话术内容不能为空");
        }

        List<Map<String, Object>> all = readQuickReplies();
        Object rawId = reply.get("id");
        Long id = rawId == null ? null : toLong(rawId);

        Map<String, Object> target = null;
        if (id != null) {
            for (Map<String, Object> item : all) {
                if (id.equals(toLong(item.get("id")))) {
                    target = item;
                    break;
                }
            }
        }
        if (target == null) {
            // 新增：分配一个自增 id，避免与历史 id 冲突
            long maxId = 0L;
            for (Map<String, Object> item : all) {
                Long itemId = toLong(item.get("id"));
                if (itemId != null && itemId > maxId) {
                    maxId = itemId;
                }
            }
            target = new HashMap<>();
            target.put("id", maxId + 1);
            all.add(target);
        }

        target.put("title", reply.get("title").toString().trim());
        target.put("content", content.toString());
        if (reply.get("tag") != null) {
            target.put("tag", reply.get("tag").toString().trim());
        }
        writeQuickReplies(all);
        log.info("保存快捷回复话术: id={}, title={}", target.get("id"), target.get("title"));
        return target;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteQuickReply(Long id) {
        if (id == null) {
            throw new BusinessException("话术 ID 不能为空");
        }
        List<Map<String, Object>> all = readQuickReplies();
        boolean removed = all.removeIf(item -> id.equals(toLong(item.get("id"))));
        if (!removed) {
            throw new BusinessException(404, "话术不存在");
        }
        writeQuickReplies(all);
        log.info("删除快捷回复话术: id={}", id);
    }

    /** 读取 chat.quick_replies 配置并反序列化为话术列表 */
    private List<Map<String, Object>> readQuickReplies() {
        String json = getConfigValue("chat.quick_replies");
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            ObjectMapper mapper = new ObjectMapper();
            return mapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            log.warn("解析快捷回复配置失败: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    /** 把话术列表序列化写回 chat.quick_replies 配置（不存在则创建） */
    private void writeQuickReplies(List<Map<String, Object>> replies) {
        try {
            String json = new ObjectMapper().writeValueAsString(replies);
            LambdaQueryWrapper<SystemConfig> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(SystemConfig::getConfigKey, "chat.quick_replies");
            SystemConfig exist = this.getOne(wrapper);
            if (exist != null) {
                exist.setConfigValue(json);
                this.updateById(exist);
            } else {
                SystemConfig config = new SystemConfig();
                config.setConfigKey("chat.quick_replies");
                config.setConfigValue(json);
                config.setDescription("客服快捷回复模板");
                this.save(config);
            }
        } catch (Exception e) {
            log.error("保存快捷回复配置失败: {}", e.getMessage());
            throw new BusinessException(500, "保存话术失败");
        }
    }

    /** 判断字段值（toString 后）是否包含关键词；ignoreEmpty=true 时仅判非空 */
    private boolean contains(Object value, String keyword) {
        return contains(value, keyword, false);
    }

    private boolean contains(Object value, String keyword, boolean ignoreEmpty) {
        if (value == null) {
            return false;
        }
        String text = value.toString();
        if (ignoreEmpty) {
            return StringUtils.hasText(text);
        }
        return text.toLowerCase().contains(keyword);
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(value.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
