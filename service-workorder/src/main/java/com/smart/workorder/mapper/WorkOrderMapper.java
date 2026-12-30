package com.smart.workorder.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smart.workorder.entity.WorkOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 工单 Mapper
 */
@Mapper
public interface WorkOrderMapper extends BaseMapper<WorkOrder> {

    /**
     * 按天统计指定时间范围内的工单创建数量
     */
    @Select("SELECT DATE_FORMAT(create_time, '%Y-%m-%d') as day, COUNT(*) as cnt " +
            "FROM work_order WHERE create_time >= #{start} AND create_time < #{end} " +
            "GROUP BY day ORDER BY day")
    List<Map<String, Object>> selectWorkOrderTrend(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}