package com.smart.customer.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.customer.entity.CustomerComplaint;
import com.smart.customer.mapper.CustomerComplaintMapper;
import com.smart.customer.service.CustomerComplaintService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 客户投诉记录服务实现
 */
@Service
public class CustomerComplaintServiceImpl extends ServiceImpl<CustomerComplaintMapper, CustomerComplaint>
        implements CustomerComplaintService {

    @Override
    public List<CustomerComplaint> listByCustomerId(Long customerId) {
        return lambdaQuery()
                .eq(CustomerComplaint::getCustomerId, customerId)
                .orderByDesc(CustomerComplaint::getCreateTime)
                .list();
    }
}
