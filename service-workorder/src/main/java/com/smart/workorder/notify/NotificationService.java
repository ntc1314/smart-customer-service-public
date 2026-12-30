package com.smart.workorder.notify;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

@Service
public class NotificationService extends ServiceImpl<NotificationMapper, NotificationEntity> {
    public Map<String, Object> list(Long recipientId, long current, long size, Boolean unreadOnly) {
        Page<NotificationEntity> page = new Page<>(Math.max(current, 1), Math.max(size, 1));
        LambdaQueryWrapper<NotificationEntity> query = new LambdaQueryWrapper<NotificationEntity>()
                .eq(NotificationEntity::getRecipientId, recipientId)
                .orderByDesc(NotificationEntity::getCreateTime);
        if (Boolean.TRUE.equals(unreadOnly)) query.eq(NotificationEntity::getIsRead, 0);
        Page<NotificationEntity> result = page(page, query);
        Map<String, Object> data = new HashMap<>();
        data.put("current", result.getCurrent());
        data.put("size", result.getSize());
        data.put("total", result.getTotal());
        data.put("pages", result.getPages());
        data.put("records", result.getRecords());
        return data;
    }

    public long unreadCount(Long recipientId) {
        return count(new LambdaQueryWrapper<NotificationEntity>()
                .eq(NotificationEntity::getRecipientId, recipientId)
                .eq(NotificationEntity::getIsRead, 0));
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean markRead(Long recipientId, Long id) {
        return update(new LambdaUpdateWrapper<NotificationEntity>()
                .eq(NotificationEntity::getId, id)
                .eq(NotificationEntity::getRecipientId, recipientId)
                .set(NotificationEntity::getIsRead, 1));
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean markAllRead(Long recipientId) {
        return update(new LambdaUpdateWrapper<NotificationEntity>()
                .eq(NotificationEntity::getRecipientId, recipientId)
                .eq(NotificationEntity::getIsRead, 0)
                .set(NotificationEntity::getIsRead, 1));
    }

    public void create(Long recipientId, String type, String title, String content, Long businessId) {
        if (recipientId == null) return;
        NotificationEntity entity = new NotificationEntity();
        entity.setRecipientId(recipientId);
        entity.setType(type);
        entity.setTitle(title);
        entity.setContent(content);
        entity.setBusinessId(businessId);
        entity.setIsRead(0);
        save(entity);
    }
}
