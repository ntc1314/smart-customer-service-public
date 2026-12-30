package com.smart.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.customer.entity.CustomerFollowUp;
import org.apache.ibatis.annotations.Mapper;

/**
 * 客户回访记录 Mapper
 */
@Mapper
public interface CustomerFollowUpMapper extends BaseMapper<CustomerFollowUp> {
}
