package com.smart.workorder.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.workorder.entity.WorkOrderLog;
import com.smart.workorder.mapper.WorkOrderLogMapper;
import com.smart.workorder.service.WorkOrderLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 工单日志服务实现
 */
@Slf4j
@Service
public class WorkOrderLogServiceImpl extends ServiceImpl<WorkOrderLogMapper, WorkOrderLog> implements WorkOrderLogService {

    @Override
    public boolean addLog(WorkOrderLog workOrderLog) {
        boolean result = this.save(workOrderLog);
        if (result) {
            log.info("添加工单日志: orderId={}, action={}", workOrderLog.getOrderId(), workOrderLog.getAction());
        }
        return result;
    }

    @Override
    public List<WorkOrderLog> getLogsByOrderId(Long orderId) {
        LambdaQueryWrapper<WorkOrderLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WorkOrderLog::getOrderId, orderId)
                .orderByDesc(WorkOrderLog::getCreateTime);
        return this.list(wrapper);
    }
}