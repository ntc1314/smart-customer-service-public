package com.smart.customer.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.customer.entity.CustomerFollowUp;

/**
 * 客户回访记录服务接口
 */
public interface CustomerFollowUpService extends IService<CustomerFollowUp> {

    /**
     * 按客户查询回访记录（时间倒序）
     */
    java.util.List<CustomerFollowUp> listByCustomerId(Long customerId);
}
