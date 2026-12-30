package com.smart.workorder.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.workorder.entity.WorkOrderLog;

import java.util.List;

/**
 * 工单日志服务接口
 */
public interface WorkOrderLogService extends IService<WorkOrderLog> {

    /**
     * 添加操作日志
     */
    boolean addLog(WorkOrderLog log);

    /**
     * 根据工单ID查询日志
     */
    List<WorkOrderLog> getLogsByOrderId(Long orderId);
}