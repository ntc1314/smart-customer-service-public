package com.smart.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.customer.entity.CustomerComplaint;
import org.apache.ibatis.annotations.Mapper;

/**
 * 客户投诉记录 Mapper
 */
@Mapper
public interface CustomerComplaintMapper extends BaseMapper<CustomerComplaint> {
}
