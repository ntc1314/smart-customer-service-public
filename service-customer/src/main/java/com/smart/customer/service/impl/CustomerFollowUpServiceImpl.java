package com.smart.customer.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.customer.entity.CustomerFollowUp;
import com.smart.customer.mapper.CustomerFollowUpMapper;
import com.smart.customer.service.CustomerFollowUpService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 客户回访记录服务实现
 */
@Service
public class CustomerFollowUpServiceImpl extends ServiceImpl<CustomerFollowUpMapper, CustomerFollowUp>
        implements CustomerFollowUpService {

    @Override
    public List<CustomerFollowUp> listByCustomerId(Long customerId) {
        return lambdaQuery()
                .eq(CustomerFollowUp::getCustomerId, customerId)
                .orderByDesc(CustomerFollowUp::getCreateTime)
                .list();
    }
}
