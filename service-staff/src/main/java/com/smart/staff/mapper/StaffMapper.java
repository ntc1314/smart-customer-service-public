package com.smart.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.staff.entity.Staff;
import org.apache.ibatis.annotations.Mapper;

/**
 * 客服人员 Mapper
 */
@Mapper
public interface StaffMapper extends BaseMapper<Staff> {
}