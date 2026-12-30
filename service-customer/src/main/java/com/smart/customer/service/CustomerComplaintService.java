package com.smart.customer.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.customer.entity.CustomerComplaint;

/**
 * 客户投诉记录服务接口
 */
public interface CustomerComplaintService extends IService<CustomerComplaint> {

    /**
     * 按客户查询投诉记录（时间倒序）
     */
    java.util.List<CustomerComplaint> listByCustomerId(Long customerId);
}
