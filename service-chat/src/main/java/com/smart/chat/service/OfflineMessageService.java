package com.smart.chat.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.chat.entity.OfflineMessage;
import com.smart.chat.mapper.OfflineMessageMapper;
import com.smart.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * 非服务时间客户留言服务（#10 下班留言）。
 */
@Slf4j
@Service
public class OfflineMessageService extends ServiceImpl<OfflineMessageMapper, OfflineMessage> {

    /**
     * 提交留言
     */
    public OfflineMessage submit(Long customerId, String customerName, String contact, String content) {
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(400, "留言内容不能为空");
        }
        OfflineMessage message = new OfflineMessage();
        message.setCustomerId(customerId);
        message.setCustomerName(customerName);
        message.setContact(contact);
        message.setContent(content);
        message.setStatus("pending");
        save(message);
        log.info("客户留言已提交: id={}, customerId={}", message.getId(), customerId);
        return message;
    }

    /**
     * 留言列表（管理员）
     */
    public Map<String, Object> list(long current, long size, String status) {
        LambdaQueryWrapper<OfflineMessage> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(status)) {
            wrapper.eq(OfflineMessage::getStatus, status);
        }
        wrapper.orderByDesc(OfflineMessage::getCreateTime);
        Page<OfflineMessage> result = page(new Page<>(Math.max(current, 1), Math.max(size, 1)), wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        map.put("pendingCount", count(new LambdaQueryWrapper<OfflineMessage>()
                .eq(OfflineMessage::getStatus, "pending")));
        return map;
    }

    /**
     * 标记留言已处理
     */
    public boolean handle(Long id, String handler, String remark) {
        OfflineMessage message = getById(id);
        if (message == null) {
            throw new BusinessException(404, "留言不存在");
        }
        message.setStatus("handled");
        message.setHandler(handler);
        message.setHandleRemark(remark);
        boolean result = updateById(message);
        log.info("客户留言已处理: id={}, handler={}", id, handler);
        return result;
    }
}
