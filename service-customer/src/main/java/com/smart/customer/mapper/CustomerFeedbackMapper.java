package com.smart.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.customer.entity.CustomerFeedback;
import org.apache.ibatis.annotations.Mapper;

/**
 * 客户满意度评价 Mapper
 */
@Mapper
public interface CustomerFeedbackMapper extends BaseMapper<CustomerFeedback> {
}
