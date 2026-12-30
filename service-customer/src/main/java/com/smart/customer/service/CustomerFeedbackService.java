package com.smart.customer.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.customer.entity.CustomerFeedback;

import java.util.List;
import java.util.Map;

/**
 * 客户满意度评价服务接口
 */
public interface CustomerFeedbackService extends IService<CustomerFeedback> {

    /**
     * 提交评价
     */
    CustomerFeedback submitFeedback(CustomerFeedback feedback);

    /**
     * 根据会话ID查询评价
     */
    CustomerFeedback getBySessionId(String sessionId);

    /**
     * 根据客服ID查询评价列表
     */
    List<CustomerFeedback> getByStaffId(Long staffId);

    /**
     * 获取客服的平均满意度评分
     */
    Double getAverageRatingByStaffId(Long staffId);

    /**
     * 分页查询评价
     */
    Map<String, Object> listFeedbacks(long current, long size, Long staffId, Integer rating);
}
