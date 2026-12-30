package com.smart.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.staff.entity.StaffSchedule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 客服排班 Mapper
 */
@Mapper
public interface StaffScheduleMapper extends BaseMapper<StaffSchedule> {
}
