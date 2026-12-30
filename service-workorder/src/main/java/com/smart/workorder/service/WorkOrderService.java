package com.smart.workorder.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.workorder.entity.WorkOrder;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 工单服务接口
 */
public interface WorkOrderService extends IService<WorkOrder> {

    /**
     * 创建工单
     * @param idempotencyKey 幂等键（前端生成请求 UUID）；为空则不做幂等校验
     */
    WorkOrder createWorkOrder(WorkOrder workOrder, String idempotencyKey);

    /**
     * 更新工单
     */
    boolean updateWorkOrder(WorkOrder workOrder);

    /**
     * 分配工单
     */
    boolean assignWorkOrder(Long id, String handler, String operator);

    /**
     * 领取工单（领取制：客服点击领取后，自己成为处理人）
     */
    boolean claimWorkOrder(Long id, String handler, String operator);

    /**
     * 状态流转
     */
    boolean changeStatus(Long id, String newStatus, String operator, String remark);

    /**
     * 解决工单
     */
    boolean resolveWorkOrder(Long id, String operator, String remark);

    /**
     * 关闭工单
     */
    boolean closeWorkOrder(Long id, String operator, String remark);

    /**
     * 转派工单
     */
    boolean transferWorkOrder(Long id, String newHandler, String operator, String reason);

    boolean reopenWorkOrder(Long id, String operator, String reason);

    /**
     * 获取工单详情（含客户联系方式）
     */
    Map<String, Object> getWorkOrderDetail(Long id);

    /**
     * 分页查询工单
     */
    Map<String, Object> listWorkOrders(long current, long size, String status, String priority, String category, String keyword);

    /**
     * 分页查询工单（带客户ID过滤，用于水平越权防护）
     */
    Map<String, Object> listWorkOrders(long current, long size, String status, String priority, String category, String keyword, Long customerId);

    /**
     * 根据客户ID查询工单
     */
    List<WorkOrder> getWorkOrdersByCustomerId(Long customerId);

    /**
     * 根据工单编号查询
     */
    WorkOrder getByOrderNo(String orderNo);

    /**
     * 统计工单（按处理人和时间范围筛选）
     */
    List<WorkOrder> listForStats(String handler, LocalDate startDate, LocalDate endDate);

    /**
     * 按天统计工单数量（用于仪表盘趋势）
     */
    Map<String, Long> getWorkOrderTrend(LocalDate startDate, LocalDate endDate);
}

