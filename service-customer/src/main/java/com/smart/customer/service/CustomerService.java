package com.smart.customer.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.customer.entity.Customer;

import java.util.Map;

/**
 * 客户服务接口
 */
public interface CustomerService extends IService<Customer> {

    /**
     * 添加客户
     */
    boolean addCustomer(Customer customer);

    /**
     * 更新客户信息
     */
    boolean updateCustomer(Customer customer);

    /**
     * 分页查询客户
     */
    Map<String, Object> listCustomers(long current, long size, String keyword, String source);

    /**
     * 根据手机号查询客户
     */
    Customer getByPhone(String phone);

    /**
     * 根据邮箱查询客户
     */
    Customer getByEmail(String email);

    /**
     * 批量根据ID获取客户档案（Map 仅含 id/name/phone/email），用于跨服务批量补全
     */
    java.util.List<Map<String, Object>> getCustomersByIds(java.util.List<Long> ids);
}