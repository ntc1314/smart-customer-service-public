package com.smart.staff.task;

import com.smart.staff.service.StaffService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 客服心跳超时清理任务。
 *
 * <p>解决的问题：客服手动置为「在线」后直接关闭浏览器，online_status 会一直停在 online，
 * 新的客户会话仍会被分配给一个已经离开的人。心跳超时后就把它置为 offline，
 * 让客服端显示的状态与真实情况保持一致。
 *
 * <p>注意：这里只把 online 改成 offline，不碰 busy / away，
 * 避免覆盖客服手动设置的「忙碌」。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StaffHeartbeatTask {

    private final StaffService staffService;

    /** 启动 30 秒后首次执行，之后每 30 秒一次（超时阈值的 1/3，收敛足够快又不打数据库）。 */
    @Scheduled(initialDelay = 30_000, fixedDelay = 30_000)
    public void expireStaleOnlineStaff() {
        try {
            int count = staffService.expireStaleOnlineStaff();
            if (count > 0) {
                log.info("客服心跳超时，已自动置为离线: count={}", count);
            }
        } catch (Exception e) {
            // 清理失败不影响正常业务，下一轮继续尝试
            log.error("客服心跳超时清理失败: {}", e.getMessage());
        }
    }
}
