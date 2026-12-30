package com.smart.customer.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.common.exception.BusinessException;
import com.smart.customer.entity.CustomerFeedback;
import com.smart.customer.mapper.CustomerFeedbackMapper;
import com.smart.customer.service.CustomerFeedbackService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户满意度评价服务实现
 */
@Slf4j
@Service
public class CustomerFeedbackServiceImpl extends ServiceImpl<CustomerFeedbackMapper, CustomerFeedback>
        implements CustomerFeedbackService {

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CustomerFeedback submitFeedback(CustomerFeedback feedback) {
        if (feedback.getRating() == null || feedback.getRating() < 1 || feedback.getRating() > 5) {
            throw new BusinessException("评分必须在1-5之间");
        }

        // 检查是否已评价
        if (StringUtils.hasText(feedback.getSessionId())) {
            CustomerFeedback exist = getBySessionId(feedback.getSessionId());
            if (exist != null) {
                throw new BusinessException("该会话已评价");
            }
        }

        this.save(feedback);
        log.info("提交满意度评价: sessionId={}, rating={}", feedback.getSessionId(), feedback.getRating());
        return feedback;
    }

    @Override
    public CustomerFeedback getBySessionId(String sessionId) {
        LambdaQueryWrapper<CustomerFeedback> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CustomerFeedback::getSessionId, sessionId);
        return this.getOne(wrapper);
    }

    @Override
    public List<CustomerFeedback> getByStaffId(Long staffId) {
        LambdaQueryWrapper<CustomerFeedback> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CustomerFeedback::getStaffId, staffId)
                .orderByDesc(CustomerFeedback::getCreateTime);
        return this.list(wrapper);
    }

    @Override
    public Double getAverageRatingByStaffId(Long staffId) {
        LambdaQueryWrapper<CustomerFeedback> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CustomerFeedback::getStaffId, staffId);
        List<CustomerFeedback> list = this.list(wrapper);
        if (list.isEmpty()) {
            return null;
        }
        return list.stream()
                .mapToDouble(f -> f.getRating() != null ? f.getRating().doubleValue() : 0)
                .average()
                .orElse(0);
    }

    @Override
    public Map<String, Object> listFeedbacks(long current, long size, Long staffId, Integer rating) {
        Page<CustomerFeedback> page = new Page<>(current, size);
        LambdaQueryWrapper<CustomerFeedback> wrapper = new LambdaQueryWrapper<>();

        if (staffId != null) {
            wrapper.eq(CustomerFeedback::getStaffId, staffId);
        }
        if (rating != null) {
            wrapper.eq(CustomerFeedback::getRating, rating);
        }

        wrapper.orderByDesc(CustomerFeedback::getCreateTime);
        Page<CustomerFeedback> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }
}
