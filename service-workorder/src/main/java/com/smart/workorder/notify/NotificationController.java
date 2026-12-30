package com.smart.workorder.notify;

import com.smart.common.vo.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/workorder/notifications")
@RequiredArgsConstructor
public class NotificationController {
    private final NotificationService notificationService;

    @GetMapping("/list")
    public Result<Map<String, Object>> list(@RequestHeader(value = "X-User-Id", required = false) Long userId,
                                            @RequestParam(defaultValue = "1") long current,
                                            @RequestParam(defaultValue = "10") long size,
                                            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return Result.success(notificationService.list(userId, current, size, unreadOnly));
    }

    @GetMapping("/unread-count")
    public Result<Long> unreadCount(@RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return Result.success(notificationService.unreadCount(userId));
    }

    @PutMapping("/{id}/read")
    public Result<Void> read(@RequestHeader(value = "X-User-Id", required = false) Long userId,
                             @PathVariable Long id) {
        notificationService.markRead(userId, id);
        return Result.success("通知已读", null);
    }

    @PutMapping("/read-all")
    public Result<Void> readAll(@RequestHeader(value = "X-User-Id", required = false) Long userId) {
        notificationService.markAllRead(userId);
        return Result.success("通知已全部读", null);
    }
}
