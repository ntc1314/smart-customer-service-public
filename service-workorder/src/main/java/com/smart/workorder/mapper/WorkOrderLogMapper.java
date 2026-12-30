package com.smart.workorder.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.workorder.entity.WorkOrderLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工单日志 Mapper
 */
@Mapper
public interface WorkOrderLogMapper extends BaseMapper<WorkOrderLog> {
}