package com.smart.chat.controller;

import com.smart.chat.entity.OfflineMessage;
import com.smart.chat.feign.StaffFeignClient;
import com.smart.chat.service.OfflineMessageService;
import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 服务时间与下班留言控制器（#10）。
 *
 * <p>客户在非服务时间可提交留言，管理员在排班页查看并标记处理。
 * 服务时间由 service-staff 的排班数据决定，本服务通过 Feign 内部接口获取
 * （客户端无法直接访问 /staff/**，故在此做一层代理）。
 */
@Slf4j
@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
public class OfflineMessageController {

    private final OfflineMessageService offlineMessageService;
    private final StaffFeignClient staffFeignClient;

    /**
     * 查询当前服务状态（客户侧据此展示营业时间与留言入口）
     */
    @GetMapping("/service-time")
    public Result<Map<String, Object>> serviceTime() {
        Result<Map<String, Object>> result = staffFeignClient.getServiceStatus();
        if (result == null || result.getData() == null) {
            // 客服服务不可用时按"服务中"处理，避免误判
            return Result.success(Map.of("inService", true, "workHoursText", "-"));
        }
        return Result.success(result.getData());
    }

    /**
     * 提交下班留言（客户）
     */
    @PostMapping("/offline-message")
    public Result<OfflineMessage> submit(
            @RequestHeader(value = "X-User-Id", required = false) Long customerId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestBody Map<String, String> body) {
        String content = body == null ? null : body.get("content");
        String contact = body == null ? null : body.get("contact");
        String name = body == null ? null : body.get("customerName");
        if (name == null || name.isBlank()) {
            name = username;
        }
        return Result.success("留言已提交，我们会尽快与您联系", offlineMessageService.submit(customerId, name, contact, content));
    }

    /**
     * 留言列表（管理员）
     */
    @GetMapping("/offline-message")
    public Result<Map<String, Object>> list(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status) {
        requireAdmin(role);
        return Result.success(offlineMessageService.list(current, size, status));
    }

    /**
     * 标记留言已处理（管理员）
     */
    @PutMapping("/offline-message/{id}/handle")
    public Result<Void> handle(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-Username", required = false) String username,
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        requireAdmin(role);
        String remark = body == null ? null : body.get("remark");
        offlineMessageService.handle(id, username, remark);
        return Result.success("留言已标记处理", null);
    }

    private void requireAdmin(String role) {
        if (!"admin".equalsIgnoreCase(role)) {
            throw new BusinessException(403, "仅管理员可查看下班留言");
        }
    }
}
