package com.smart.customer.controller;

import com.smart.common.vo.Result;
import com.smart.customer.entity.CustomerComplaint;
import com.smart.customer.entity.CustomerFollowUp;
import com.smart.customer.service.CustomerComplaintService;
import com.smart.customer.service.CustomerFollowUpService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 客户服务全记录控制器（360° 视图：投诉记录 + 回访记录）
 * <p>
 * 历史对话、历史工单分别由 service-chat / service-workorder 提供，
 * 本控制器补齐投诉与回访两类记录，四者在前端客户详情页聚合展示。
 */
@RestController
@RequestMapping("/customer")
@RequiredArgsConstructor
public class CustomerServiceRecordController {

    private final CustomerComplaintService complaintService;
    private final CustomerFollowUpService followUpService;

    // ==================== 投诉记录 ====================

    /**
     * 查询某客户的全部投诉记录（时间倒序）
     */
    @GetMapping("/{customerId}/complaints")
    public Result<List<CustomerComplaint>> listComplaints(
            @PathVariable Long customerId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireStaffOrAdmin(role);
        return Result.success(complaintService.listByCustomerId(customerId));
    }

    /**
     * 代录投诉记录（客服/管理员在客户详情页补录，演示数据也可由此生成）
     */
    @PostMapping("/{customerId}/complaints")
    public Result<CustomerComplaint> addComplaint(
            @PathVariable Long customerId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody CustomerComplaint complaint) {
        requireStaffOrAdmin(role);
        complaint.setId(null);
        complaint.setCustomerId(customerId);
        if (complaint.getStatus() == null || complaint.getStatus().isBlank()) {
            complaint.setStatus("pending");
        }
        complaintService.save(complaint);
        return Result.success("投诉记录已创建", complaint);
    }

    /**
     * 更新投诉记录（状态流转 / 处理回复）
     */
    @PutMapping("/complaints/{id}")
    public Result<Void> updateComplaint(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody CustomerComplaint patch) {
        requireStaffOrAdmin(role);
        CustomerComplaint exists = complaintService.getById(id);
        if (exists == null) {
            throw new com.smart.common.exception.BusinessException(404, "投诉记录不存在");
        }
        patch.setId(id);
        patch.setCustomerId(null);
        complaintService.updateById(patch);
        return Result.success("投诉记录已更新", null);
    }

    // ==================== 回访记录 ====================

    /**
     * 查询某客户的全部回访记录（时间倒序）
     */
    @GetMapping("/{customerId}/follow-ups")
    public Result<List<CustomerFollowUp>> listFollowUps(
            @PathVariable Long customerId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireStaffOrAdmin(role);
        return Result.success(followUpService.listByCustomerId(customerId));
    }

    /**
     * 新建回访记录（客服/管理员录入）
     */
    @PostMapping("/{customerId}/follow-ups")
    public Result<CustomerFollowUp> addFollowUp(
            @PathVariable Long customerId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody CustomerFollowUp followUp) {
        requireStaffOrAdmin(role);
        followUp.setId(null);
        followUp.setCustomerId(customerId);
        if (followUp.getStatus() == null || followUp.getStatus().isBlank()) {
            followUp.setStatus("planned");
        }
        followUpService.save(followUp);
        return Result.success("回访记录已创建", followUp);
    }

    /**
     * 更新回访记录（记录结果 / 标记完成）
     */
    @PutMapping("/follow-ups/{id}")
    public Result<Void> updateFollowUp(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody CustomerFollowUp patch) {
        requireStaffOrAdmin(role);
        CustomerFollowUp exists = followUpService.getById(id);
        if (exists == null) {
            throw new com.smart.common.exception.BusinessException(404, "回访记录不存在");
        }
        patch.setId(id);
        patch.setCustomerId(null);
        // 标记完成时自动补记回访时间
        if ("done".equalsIgnoreCase(patch.getStatus()) && patch.getVisitTime() == null) {
            patch.setVisitTime(LocalDateTime.now());
        }
        followUpService.updateById(patch);
        return Result.success("回访记录已更新", null);
    }

    private void requireStaffOrAdmin(String role) {
        if (!"admin".equalsIgnoreCase(role) && !"staff".equalsIgnoreCase(role)) {
            throw new com.smart.common.exception.BusinessException(403, "仅管理员或客服可访问客户服务记录");
        }
    }

    // ==================== 内部接口（服务间 Feign 调用，不经网关） ====================

    /**
     * 创建回访任务（内部调用）。
     * <p>典型场景：客户提交差评后，service-chat 通过 Feign 自动生成待回访任务。
     * 该路径仅用于服务间直连，网关对 {@code /customer/**} 已限制为管理员/客服，
     * 客户角色无法触达，故此处不再重复角色校验。
     */
    @PostMapping("/internal/follow-ups")
    public Result<CustomerFollowUp> createFollowUpInternal(@RequestBody CustomerFollowUp followUp) {
        if (followUp.getCustomerId() == null) {
            throw new com.smart.common.exception.BusinessException(400, "customerId 不能为空");
        }
        if (followUp.getContent() == null || followUp.getContent().isBlank()) {
            throw new com.smart.common.exception.BusinessException(400, "回访内容不能为空");
        }
        followUp.setId(null);
        if (followUp.getStatus() == null || followUp.getStatus().isBlank()) {
            followUp.setStatus("planned");
        }
        if (followUp.getSource() == null || followUp.getSource().isBlank()) {
            followUp.setSource("manual");
        }
        followUpService.save(followUp);
        return Result.success("回访任务已创建", followUp);
    }
}
