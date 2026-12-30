package com.smart.customer.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.common.exception.BusinessException;
import com.smart.customer.entity.Customer;
import com.smart.customer.mapper.CustomerMapper;
import com.smart.customer.service.CustomerService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 客户服务实现
 */
@Slf4j
@Service
public class CustomerServiceImpl extends ServiceImpl<CustomerMapper, Customer> implements CustomerService {

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean addCustomer(Customer customer) {
        // 检查手机号是否已存在
        if (StringUtils.hasText(customer.getPhone())) {
            Customer existByPhone = getByPhone(customer.getPhone());
            if (existByPhone != null) {
                throw new BusinessException("该手机号已注册");
            }
        }

        // 检查邮箱是否已存在
        if (StringUtils.hasText(customer.getEmail())) {
            Customer existByEmail = getByEmail(customer.getEmail());
            if (existByEmail != null) {
                throw new BusinessException("该邮箱已注册");
            }
        }

        boolean result = this.save(customer);
        if (result) {
            log.info("添加客户成功: name={}, phone={}", customer.getName(), customer.getPhone());
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateCustomer(Customer customer) {
        Customer existCustomer = this.getById(customer.getId());
        if (existCustomer == null) {
            throw new BusinessException("客户不存在");
        }

        // 关联账号是身份边界，编辑资料时禁止清空或改绑到其他 sys_user。
        if (customer.getUserId() == null) {
            customer.setUserId(existCustomer.getUserId());
        } else if (existCustomer.getUserId() != null
                && !existCustomer.getUserId().equals(customer.getUserId())) {
            throw new BusinessException(400, "客户档案不允许修改关联登录账号");
        }

        // 如果修改了手机号，检查是否与其他客户重复
        if (StringUtils.hasText(customer.getPhone()) && !customer.getPhone().equals(existCustomer.getPhone())) {
            Customer existByPhone = getByPhone(customer.getPhone());
            if (existByPhone != null && !existByPhone.getId().equals(customer.getId())) {
                throw new BusinessException("该手机号已被其他客户使用");
            }
        }

        // 如果修改了邮箱，检查是否与其他客户重复
        if (StringUtils.hasText(customer.getEmail()) && !customer.getEmail().equals(existCustomer.getEmail())) {
            Customer existByEmail = getByEmail(customer.getEmail());
            if (existByEmail != null && !existByEmail.getId().equals(customer.getId())) {
                throw new BusinessException("该邮箱已被其他客户使用");
            }
        }

        customer.setCreateTime(null);
        boolean result = this.updateById(customer);
        if (result) {
            log.info("更新客户成功: id={}", customer.getId());
        }
        return result;
    }

    @Override
    public Map<String, Object> listCustomers(long current, long size, String keyword, String source) {
        Page<Customer> page = new Page<>(current, size);
        LambdaQueryWrapper<Customer> wrapper = new LambdaQueryWrapper<>();

        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(Customer::getName, keyword)
                    .or().like(Customer::getPhone, keyword)
                    .or().like(Customer::getEmail, keyword));
        }
        if (StringUtils.hasText(source)) {
            wrapper.eq(Customer::getSource, source);
        }

        wrapper.orderByDesc(Customer::getCreateTime);
        Page<Customer> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    public Customer getByPhone(String phone) {
        LambdaQueryWrapper<Customer> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Customer::getPhone, phone);
        return this.getOne(wrapper);
    }

    @Override
    public Customer getByEmail(String email) {
        LambdaQueryWrapper<Customer> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Customer::getEmail, email);
        return this.getOne(wrapper);
    }

    @Override
    public List<Map<String, Object>> getCustomersByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        // MyBatis-Plus 批量主键查询，一次 SQL 替代 N 次单查，避免跨服务 Feign N+1
        List<Customer> customers = this.listByIds(ids);
        return customers.stream().map(c -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", c.getId());
            m.put("name", c.getName());
            m.put("phone", c.getPhone());
            m.put("email", c.getEmail());
            m.put("vipLevel", c.getVipLevel() != null ? c.getVipLevel() : 0);
            return m;
        }).collect(Collectors.toList());
    }
}
