package com.smart.workorder.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.common.constant.CommonConst;
import com.smart.common.vo.Result;
import com.smart.common.exception.BusinessException;
import com.smart.workorder.entity.WorkOrder;
import com.smart.workorder.entity.WorkOrderLog;
import com.smart.workorder.feign.CustomerFeignClient;
import com.smart.workorder.notify.WorkOrderEventListener;
import com.smart.workorder.mapper.WorkOrderMapper;
import com.smart.workorder.service.WorkOrderLogService;
import com.smart.workorder.service.WorkOrderService;
import com.smart.workorder.sla.SlaPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 工单服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkOrderServiceImpl extends ServiceImpl<WorkOrderMapper, WorkOrder> implements WorkOrderService {

    private final WorkOrderLogService workOrderLogService;
    private final ApplicationEventPublisher eventPublisher;
    private final CustomerFeignClient customerFeignClient;
    private final StringRedisTemplate stringRedisTemplate;

    /** 客户档案缓存前缀（Redis Hash：name/phone/email），TTL 30 分钟 */
    private static final String CUSTOMER_CACHE_PREFIX = "scs:wo:customer:";
    /** 工单创建幂等键前缀，TTL 30 秒 */
    private static final String IDEMPOTENCY_PREFIX = "scs:wo:idem:";
    private static final long CACHE_TTL_MINUTES = 30;
    private static final long IDEMPOTENCY_TTL_SECONDS = 30;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WorkOrder createWorkOrder(WorkOrder workOrder, String idempotencyKey) {
        // ===== 幂等校验（修诊断报告 4.5）：同一请求 UUID 30 秒内重复提交只创建一张工单 =====
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            String lockKey = IDEMPOTENCY_PREFIX + idempotencyKey;
            String existing = stringRedisTemplate.opsForValue().get(lockKey);
            if (existing != null && !"PROCESSING".equals(existing)) {
                // 幂等命中：返回首次创建的同一条工单
                WorkOrder prev = this.lambdaQuery().eq(WorkOrder::getOrderNo, existing).one();
                if (prev != null) {
                    log.info("工单创建幂等命中，返回已有工单: idempotencyKey={}, orderNo={}", idempotencyKey, existing);
                    return prev;
                }
                // 键存在但工单已不存在（脏键，如工单被物理删除），清理后按新请求处理
                stringRedisTemplate.delete(lockKey);
            }
            // SETNX 占位（处理中），失败说明 30 秒内并发重复提交
            Boolean acquired = stringRedisTemplate.opsForValue()
                    .setIfAbsent(lockKey, "PROCESSING", IDEMPOTENCY_TTL_SECONDS, TimeUnit.SECONDS);
            if (Boolean.FALSE.equals(acquired)) {
                throw new BusinessException(429, "工单提交过于频繁，请稍后再试");
            }
            // 事务回滚时清理占位键，避免残留的 PROCESSING 让同键请求在 30 秒内被误判为重复提交（建议-15）
            registerIdempotencyRollbackCleanup(lockKey);
        }

        // 生成工单编号：WO + yyyyMMdd + 6位序号
        String orderNo = generateOrderNo();
        workOrder.setOrderNo(orderNo);

        // 设置默认值
        if (workOrder.getStatus() == null) {
            workOrder.setStatus(CommonConst.WORKORDER_STATUS_PENDING);
        }
        if (workOrder.getPriority() == null) {
            workOrder.setPriority(CommonConst.PRIORITY_MEDIUM);
        }

        // SLA：按优先级计算首次响应/解决截止时间，供倒计时与超时升级使用
        SlaPolicy.applyDeadlines(workOrder, LocalDateTime.now());

        // 如果提供了客户ID但没有客户姓名，通过批量接口（带本地缓存）获取，避免跨服务单查
        if (workOrder.getCustomerId() != null && !StringUtils.hasText(workOrder.getCustomerName())) {
            try {
                Map<String, Object> customer = getCustomersByIds(List.of(workOrder.getCustomerId()))
                        .get(workOrder.getCustomerId());
                if (customer != null) {
                    Object realName = customer.get("name");
                    if (realName != null && StringUtils.hasText(realName.toString())) {
                        workOrder.setCustomerName(realName.toString());
                        log.info("通过批量接口获取客户姓名: customerId={}, name={}", workOrder.getCustomerId(), realName);
                    } else {
                        workOrder.setCustomerName("客户" + workOrder.getCustomerId());
                    }
                } else {
                    workOrder.setCustomerName("客户" + workOrder.getCustomerId());
                }
            } catch (Exception e) {
                // Feign调用完全失败时也不阻塞工单创建
                workOrder.setCustomerName("客户" + workOrder.getCustomerId());
                log.warn("调用客户服务获取姓名失败，使用降级显示: customerId={}, error={}",
                    workOrder.getCustomerId(), e.getMessage());
            }
        }

        this.save(workOrder);

        // 幂等键写入真实工单号，供重复请求直接返回同一工单
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            stringRedisTemplate.opsForValue().set(IDEMPOTENCY_PREFIX + idempotencyKey, orderNo, IDEMPOTENCY_TTL_SECONDS, TimeUnit.SECONDS);
        }

        // 记录日志
        WorkOrderLog orderLog = new WorkOrderLog();
        orderLog.setOrderId(workOrder.getId());
        orderLog.setAction("create");
        orderLog.setRemark("创建工单");
        workOrderLogService.addLog(orderLog);

        log.info("创建工单成功: orderNo={}", orderNo);
        return workOrder;
    }

    /**
     * 注册事务完成回调：事务未提交成功（回滚）时删除幂等占位键。
     * 否则异常路径会残留 "PROCESSING" 占位，使同键请求在 TTL 内被误判为并发重复提交（建议-15）。
     */
    private void registerIdempotencyRollbackCleanup(String lockKey) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                    try {
                        stringRedisTemplate.delete(lockKey);
                        log.warn("工单创建事务未提交，已清理幂等占位键: {}", lockKey);
                    } catch (Exception e) {
                        log.error("清理幂等占位键失败: {}", lockKey, e);
                    }
                }
            }
        });
    }

    /**
     * 批量获取客户档案（修诊断报告 3.1）：一次 Feign 批量查询 + 本地 Redis 缓存 30 分钟，
     * 避免工单侧跨服务 N+1。返回 customerId → 档案（id/name/phone/email）的映射。
     */
    private Map<Long, Map<String, Object>> getCustomersByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        List<Long> distinctIds = ids.stream().distinct().filter(Objects::nonNull).collect(Collectors.toList());
        Map<Long, Map<String, Object>> result = new HashMap<>();
        List<Long> miss = new ArrayList<>();
        for (Long id : distinctIds) {
            Map<Object, Object> cached = stringRedisTemplate.opsForHash().entries(CUSTOMER_CACHE_PREFIX + id);
            if (!cached.isEmpty()) {
                Map<String, Object> prof = new HashMap<>();
                cached.forEach((k, v) -> prof.put(String.valueOf(k), v));
                prof.put("id", id);
                result.put(id, prof);
            } else {
                miss.add(id);
            }
        }
        if (!miss.isEmpty()) {
            try {
                Result<List<Map<String, Object>>> resp = customerFeignClient.getCustomersByIds(miss);
                if (resp != null && resp.getCode() == 200 && resp.getData() != null) {
                    for (Map<String, Object> c : resp.getData()) {
                        Object idObj = c.get("id");
                        Long cid = idObj instanceof Number ? ((Number) idObj).longValue() : Long.valueOf(String.valueOf(idObj));
                        result.put(cid, c);
                        Map<String, Object> fields = new HashMap<>();
                        if (c.get("name") != null) fields.put("name", c.get("name"));
                        if (c.get("phone") != null) fields.put("phone", c.get("phone"));
                        if (c.get("email") != null) fields.put("email", c.get("email"));
                        if (!fields.isEmpty()) {
                            stringRedisTemplate.opsForHash().putAll(CUSTOMER_CACHE_PREFIX + cid, fields);
                            stringRedisTemplate.expire(CUSTOMER_CACHE_PREFIX + cid, CACHE_TTL_MINUTES, TimeUnit.MINUTES);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("批量获取客户档案失败（将走降级）: ids={}, error={}", miss, e.getMessage());
            }
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateWorkOrder(WorkOrder workOrder) {
        WorkOrder existOrder = this.getById(workOrder.getId());
        if (existOrder == null) {
            throw new BusinessException("工单不存在");
        }

        // 不允许修改编号、创建时间等系统字段
        workOrder.setOrderNo(null);
        workOrder.setCreateTime(null);

        return this.updateById(workOrder);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean assignWorkOrder(Long id, String handler, String operator) {
        WorkOrder order = this.getById(id);
        if (order == null) {
            throw new BusinessException("工单不存在");
        }

        if (!CommonConst.WORKORDER_STATUS_PENDING.equals(order.getStatus())
                && !CommonConst.WORKORDER_STATUS_PROCESSING.equals(order.getStatus())) {
            throw new BusinessException("当前状态不允许分配");
        }

        LambdaUpdateWrapper<WorkOrder> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(WorkOrder::getId, id)
                .set(WorkOrder::getHandler, handler)
                .set(WorkOrder::getStatus, CommonConst.WORKORDER_STATUS_PROCESSING);

        boolean result = this.update(updateWrapper);
        if (result) {
            WorkOrderLog orderLog = new WorkOrderLog();
            orderLog.setOrderId(id);
            orderLog.setOperator(operator);
            orderLog.setAction("assign");
            orderLog.setRemark("分配工单给: " + handler);
            workOrderLogService.addLog(orderLog);
            eventPublisher.publishEvent(new WorkOrderEventListener.WorkOrderAssignedEvent(id, handler));
            log.info("分配工单: id={}, handler={}", id, handler);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean claimWorkOrder(Long id, String handler, String operator) {
        WorkOrder order = this.getById(id);
        if (order == null) {
            throw new BusinessException("工单不存在");
        }
        if (!CommonConst.WORKORDER_STATUS_PENDING.equals(order.getStatus())) {
            throw new BusinessException("当前状态不允许领取，仅待处理工单可领取");
        }
        if (!StringUtils.hasText(handler)) {
            throw new BusinessException("领取人身份缺失，请重新登录");
        }

        // 乐观锁：更新条件带上 pending 状态，两个客服并发领取同一工单时只有一个 update 能生效，
        // 后到者影响行数为 0，避免"两人都以为领到了"（与 ChatSessionServiceImpl.acceptSession 一致，建议-2）
        LambdaUpdateWrapper<WorkOrder> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(WorkOrder::getId, id)
                .eq(WorkOrder::getStatus, CommonConst.WORKORDER_STATUS_PENDING)
                .set(WorkOrder::getHandler, handler)
                .set(WorkOrder::getStatus, CommonConst.WORKORDER_STATUS_PROCESSING);

        boolean result = this.update(updateWrapper);
        if (!result) {
            // 影响行数为 0：工单已被其他客服抢先领取（乐观锁冲突）
            throw new BusinessException("工单已被其他客服领取，请刷新后重试");
        }
        WorkOrderLog orderLog = new WorkOrderLog();
        orderLog.setOrderId(id);
        orderLog.setOperator(operator);
        orderLog.setAction("claim");
        orderLog.setRemark("客服领取工单: " + handler);
        workOrderLogService.addLog(orderLog);
        log.info("领取工单: id={}, handler={}", id, handler);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean changeStatus(Long id, String newStatus, String operator, String remark) {
        WorkOrder order = this.getById(id);
        if (order == null) {
            throw new BusinessException("工单不存在");
        }

        String oldStatus = normalizeStatus(order.getStatus());
        String normalizedStatus = normalizeStatus(newStatus);

        // 状态流转校验
        validateStatusTransition(oldStatus, normalizedStatus);

        LambdaUpdateWrapper<WorkOrder> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(WorkOrder::getId, id)
                .set(WorkOrder::getStatus, normalizedStatus);

        // 根据状态设置时间
        if (CommonConst.WORKORDER_STATUS_RESOLVED.equals(normalizedStatus)) {
            updateWrapper.set(WorkOrder::getResolveTime, LocalDateTime.now());
        } else if (CommonConst.WORKORDER_STATUS_CLOSED.equals(normalizedStatus)) {
            updateWrapper.set(WorkOrder::getCloseTime, LocalDateTime.now());
        }

        boolean result = this.update(updateWrapper);
        if (result) {
            WorkOrderLog orderLog = new WorkOrderLog();
            orderLog.setOrderId(id);
            orderLog.setOperator(operator);
            orderLog.setAction("status_change");
            orderLog.setRemark(String.format("状态变更: %s -> %s. %s", oldStatus, normalizedStatus,
                    remark != null ? remark : ""));
            workOrderLogService.addLog(orderLog);
            // 工单被解决时通知客户
            if (CommonConst.WORKORDER_STATUS_RESOLVED.equals(normalizedStatus) && order.getCustomerId() != null) {
                eventPublisher.publishEvent(new WorkOrderEventListener.WorkOrderResolvedEvent(id, order.getCustomerId()));
            }
            log.info("工单状态变更: id={}, {} -> {}", id, oldStatus, normalizedStatus);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean resolveWorkOrder(Long id, String operator, String remark) {
        return changeStatus(id, CommonConst.WORKORDER_STATUS_RESOLVED, operator, remark);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean closeWorkOrder(Long id, String operator, String remark) {
        return changeStatus(id, CommonConst.WORKORDER_STATUS_CLOSED, operator, remark);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean transferWorkOrder(Long id, String newHandler, String operator, String reason) {
        WorkOrder order = this.getById(id);
        if (order == null) {
            throw new BusinessException("工单不存在");
        }

        String oldStatus = order.getStatus();
        // 只有处理中和待处理状态的工单可以转派
        if (!CommonConst.WORKORDER_STATUS_PENDING.equals(oldStatus)
                && !CommonConst.WORKORDER_STATUS_PROCESSING.equals(oldStatus)) {
            throw new BusinessException("当前状态不允许转派，只有待处理或处理中的工单可转派");
        }

        String oldHandler = order.getHandler();

        LambdaUpdateWrapper<WorkOrder> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(WorkOrder::getId, id)
                .set(WorkOrder::getHandler, newHandler)
                .set(WorkOrder::getTransferReason, reason)
                .set(WorkOrder::getStatus, CommonConst.WORKORDER_STATUS_TRANSFERRED);

        boolean result = this.update(updateWrapper);
        if (result) {
            WorkOrderLog orderLog = new WorkOrderLog();
            orderLog.setOrderId(id);
            orderLog.setOperator(operator);
            orderLog.setAction("transfer");
            String remark = String.format("转派工单: %s -> %s. 原因: %s",
                    oldHandler != null ? oldHandler : "未分配",
                    newHandler,
                    reason != null ? reason : "无");
            orderLog.setRemark(remark);
            workOrderLogService.addLog(orderLog);
            eventPublisher.publishEvent(new WorkOrderEventListener.WorkOrderTransferredEvent(id, oldHandler, newHandler));
            log.info("转派工单: id={}, {} -> {}", id, oldHandler, newHandler);
        }
        return result;
    }

    @Override
    public Map<String, Object> listWorkOrders(long current, long size, String status, String priority, String category, String keyword) {
        return listWorkOrders(current, size, status, priority, category, keyword, null);
    }

    @Override
    public Map<String, Object> listWorkOrders(long current, long size, String status, String priority, String category, String keyword, Long customerId) {
        Page<WorkOrder> page = new Page<>(current, size);
        LambdaQueryWrapper<WorkOrder> wrapper = new LambdaQueryWrapper<>();

        if (customerId != null) {
            wrapper.eq(WorkOrder::getCustomerId, customerId);
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(WorkOrder::getStatus, status);
        }
        if (StringUtils.hasText(priority)) {
            wrapper.eq(WorkOrder::getPriority, priority);
        }
        if (StringUtils.hasText(category)) {
            wrapper.eq(WorkOrder::getCategory, category);
        }
        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(WorkOrder::getOrderNo, keyword)
                    .or().like(WorkOrder::getTitle, keyword)
                    .or().like(WorkOrder::getCustomerName, keyword)
                    .or().like(WorkOrder::getDescription, keyword)
                    .or().like(WorkOrder::getHandler, keyword));
        }

        wrapper.orderByDesc(WorkOrder::getCreateTime);
        Page<WorkOrder> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    public List<WorkOrder> getWorkOrdersByCustomerId(Long customerId) {
        LambdaQueryWrapper<WorkOrder> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WorkOrder::getCustomerId, customerId)
                .orderByDesc(WorkOrder::getCreateTime);
        return this.list(wrapper);
    }

    @Override
    public WorkOrder getByOrderNo(String orderNo) {
        LambdaQueryWrapper<WorkOrder> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WorkOrder::getOrderNo, orderNo);
        return this.getOne(wrapper);
    }

    @Override
    public List<WorkOrder> listForStats(String handler, LocalDate startDate, LocalDate endDate) {
        LambdaQueryWrapper<WorkOrder> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(handler)) {
            wrapper.eq(WorkOrder::getHandler, handler);
        }
        if (startDate != null) {
            wrapper.ge(WorkOrder::getCreateTime, startDate.atStartOfDay());
        }
        if (endDate != null) {
            wrapper.le(WorkOrder::getCreateTime, endDate.plusDays(1).atStartOfDay());
        }
        return this.list(wrapper);
    }

    @Override
    public Map<String, Long> getWorkOrderTrend(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime end = endDate.plusDays(1).atStartOfDay();
        List<Map<String, Object>> rows = baseMapper.selectWorkOrderTrend(start, end);
        Map<String, Long> trend = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String day = String.valueOf(row.get("day"));
            Long cnt = ((Number) row.get("cnt")).longValue();
            trend.put(day, cnt);
        }
        return trend;
    }

    /**
     * 生成工单编号。编号唯一性由数据库唯一索引兜底，不依赖单实例内存计数器，
     * 因此服务重启或多实例部署时不会从 1 重新开始造成重复。
     */
    private String generateOrderNo() {
        String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "WO" + today + suffix;
    }

    /**
     * 校验状态流转是否合法
     */
    private void validateStatusTransition(String oldStatus, String newStatus) {
        if (!StringUtils.hasText(oldStatus) || !StringUtils.hasText(newStatus)) {
            throw new BusinessException("工单状态不能为空");
        }
        if (newStatus.equals(oldStatus)) {
            throw new BusinessException("新状态与当前状态相同");
        }

        switch (oldStatus) {
            case CommonConst.WORKORDER_STATUS_PENDING:
                if (!CommonConst.WORKORDER_STATUS_PROCESSING.equals(newStatus)
                        && !CommonConst.WORKORDER_STATUS_CLOSED.equals(newStatus)
                        && !CommonConst.WORKORDER_STATUS_TRANSFERRED.equals(newStatus)) {
                    throw new BusinessException("待处理工单只能变更为处理中、已转派或已关闭");
                }
                break;
            case CommonConst.WORKORDER_STATUS_PROCESSING:
                if (!CommonConst.WORKORDER_STATUS_RESOLVED.equals(newStatus)
                        && !CommonConst.WORKORDER_STATUS_PENDING.equals(newStatus)
                        && !CommonConst.WORKORDER_STATUS_CLOSED.equals(newStatus)
                        && !CommonConst.WORKORDER_STATUS_TRANSFERRED.equals(newStatus)) {
                    throw new BusinessException("处理中工单只能变更为已解决、待处理、已转派或已关闭");
                }
                break;
            case CommonConst.WORKORDER_STATUS_TRANSFERRED:
                if (!CommonConst.WORKORDER_STATUS_PROCESSING.equals(newStatus)
                        && !CommonConst.WORKORDER_STATUS_CLOSED.equals(newStatus)) {
                    throw new BusinessException("已转派工单只能变更为处理中或已关闭");
                }
                break;
            case CommonConst.WORKORDER_STATUS_RESOLVED:
                if (!CommonConst.WORKORDER_STATUS_CLOSED.equals(newStatus)
                        && !CommonConst.WORKORDER_STATUS_PROCESSING.equals(newStatus)) {
                    throw new BusinessException("已解决工单只能变更为已关闭或重新处理");
                }
                break;
            case CommonConst.WORKORDER_STATUS_CLOSED:
                throw new BusinessException("已关闭工单不能变更状态");
            default:
                throw new BusinessException("未知的工单状态: " + oldStatus);
        }
    }

    private String normalizeStatus(String status) {
        return status == null ? null : status.trim().toLowerCase();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean reopenWorkOrder(Long id, String operator, String reason) {
        if (!StringUtils.hasText(reason)) throw new BusinessException("重开原因不能为空");
        WorkOrder order = this.getById(id);
        if (order == null) throw new BusinessException("工单不存在");
        String currentStatus = normalizeStatus(order.getStatus());
        if (!CommonConst.WORKORDER_STATUS_RESOLVED.equals(currentStatus) && !CommonConst.WORKORDER_STATUS_CLOSED.equals(currentStatus)) throw new BusinessException("仅已解决或已关闭工单可以重开");
        boolean result = this.update(new LambdaUpdateWrapper<WorkOrder>().eq(WorkOrder::getId, id).set(WorkOrder::getStatus, CommonConst.WORKORDER_STATUS_PENDING).set(WorkOrder::getResolveTime, null).set(WorkOrder::getCloseTime, null));
        if (result) { WorkOrderLog logEntry = new WorkOrderLog(); logEntry.setOrderId(id); logEntry.setOperator(operator); logEntry.setAction("reopen"); logEntry.setRemark(String.format("工单重开: %s -> pending. 原因: %s", currentStatus, reason)); workOrderLogService.addLog(logEntry); eventPublisher.publishEvent(new WorkOrderEventListener.WorkOrderReopenedEvent(id, order.getHandler())); }
        return result;
    }

    /**
     * 获取工单详情视图：在工单基础字段之外，补查客户联系方式（手机/邮箱），
     * 供客服端工单详情页右侧"客户信息"面板展示。
     */
    @Override
    public Map<String, Object> getWorkOrderDetail(Long id) {
        WorkOrder workOrder = this.getById(id);
        if (workOrder == null) {
            return null;
        }
        Map<String, Object> vo = new LinkedHashMap<>();
        vo.put("id", workOrder.getId());
        vo.put("orderNo", workOrder.getOrderNo());
        vo.put("customerId", workOrder.getCustomerId());
        vo.put("customerName", workOrder.getCustomerName());
        vo.put("title", workOrder.getTitle());
        vo.put("category", workOrder.getCategory());
        vo.put("priority", workOrder.getPriority());
        vo.put("description", workOrder.getDescription());
        vo.put("relatedChatId", workOrder.getRelatedChatId());
        vo.put("handler", workOrder.getHandler());
        vo.put("transferReason", workOrder.getTransferReason());
        vo.put("status", workOrder.getStatus());
        vo.put("createTime", workOrder.getCreateTime());
        vo.put("updateTime", workOrder.getUpdateTime());
        vo.put("resolveTime", workOrder.getResolveTime());
        vo.put("closeTime", workOrder.getCloseTime());
        // SLA：倒计时与超时升级状态（V28）
        vo.put("responseDeadline", workOrder.getResponseDeadline());
        vo.put("resolveDeadline", workOrder.getResolveDeadline());
        vo.put("slaStatus", workOrder.getSlaStatus());
        vo.put("escalated", workOrder.getEscalated());
        if (workOrder.getCustomerId() != null) {
            try {
                Map<String, Object> customer = getCustomersByIds(List.of(workOrder.getCustomerId()))
                        .get(workOrder.getCustomerId());
                if (customer != null) {
                    // 工单创建时可能未带出客户姓名（如客服手动建单且 customer 表当时缺失），
                    // 详情页再从 customer 服务回填，保证右侧客户信息面板不空白。
                    if (!StringUtils.hasText(workOrder.getCustomerName())) {
                        Object name = customer.get("name");
                        if (name != null && StringUtils.hasText(name.toString())) {
                            vo.put("customerName", name.toString());
                        } else {
                            vo.put("customerName", "客户" + workOrder.getCustomerId());
                        }
                    }
                    vo.put("customerPhone", customer.get("phone"));
                    vo.put("customerEmail", customer.get("email"));
                }
            } catch (Exception e) {
                log.warn("查询客户联系方式失败: customerId={}, error={}", workOrder.getCustomerId(), e.getMessage());
            }
        }
        return vo;
    }
}






