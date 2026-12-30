package com.smart.chat.controller;

import com.smart.chat.service.StaffCountSyncService;
import com.smart.common.vo.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 会话计数同步监控接口
 */
@RestController
@RequestMapping("/monitor")
public class SyncMonitorController {

    @Autowired
    private StaffCountSyncService staffCountSyncService;

    /**
     * 获取会话计数同步状态
     */
    @GetMapping("/staff-count-sync")
    public Result<Map<String, Object>> getSyncStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("retryQueueSize", staffCountSyncService.getRetryQueueSize());
        status.put("timestamp", System.currentTimeMillis());
        return Result.success(status);
    }
}
