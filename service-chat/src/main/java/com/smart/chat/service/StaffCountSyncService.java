package com.smart.chat.service;

import com.smart.chat.feign.StaffFeignClient;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 客服会话计数同步服务
 * 重试队列由本地 ConcurrentHashMap 改为 Redis Hash，保证多 chat 实例间计数重试任务一致；
 * 定时消费用 SETNX 分布式锁保证同一时刻仅一个实例消费（创新 I6 分布式一致性的基础）。
 */
@Slf4j
@Service
public class StaffCountSyncService {

    @Autowired
    private StaffFeignClient staffFeignClient;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /** 重试队列 Redis Hash：field=staffId, value="inc:retryCount" 或 "dec:retryCount" */
    private static final String RETRY_QUEUE_KEY = "scs:staff:count:retry";
    /** 分布式锁 key，保证多实例下仅一个实例消费重试队列 */
    private static final String RETRY_LOCK_KEY = "scs:staff:count:retry:lock";
    private static final long LOCK_EXPIRE_SECONDS = 30;

    private static final int MAX_RETRIES = 10;

    /**
     * 死信队列 Redis Hash：field=staffId, value="inc|dec:retryCount:失败时间戳"。
     * 重试达到上限的同步任务转存于此，而不是直接丢弃，供人工或后续对账流程修正偏差（建议-4）。
     */
    private static final String DEAD_LETTER_KEY = "scs:staff:count:deadletter";

    public void incrementWithRetry(Long staffId) {
        try {
            Result<Void> result = staffFeignClient.incrementSessionCount(staffId);
            if (result == null || (result.getCode() != 200 && result.getCode() != 0)) {
                log.warn("客服会话计数+1失败，加入 Redis 重试队列: staffId={}, result={}", staffId, result != null ? result.getMessage() : "null");
                addToRetryQueue(staffId, true);
            } else {
                log.info("客服会话计数+1成功: staffId={}", staffId);
            }
        } catch (Exception e) {
            log.error("客服会话计数+1异常，加入 Redis 重试队列: staffId={}, error={}", staffId, e.getMessage());
            addToRetryQueue(staffId, true);
        }
    }

    public void decrementWithRetry(Long staffId) {
        try {
            Result<Void> result = staffFeignClient.decrementSessionCount(staffId);
            if (result == null || (result.getCode() != 200 && result.getCode() != 0)) {
                log.warn("客服会话计数-1失败，加入 Redis 重试队列: staffId={}, result={}", staffId, result != null ? result.getMessage() : "null");
                addToRetryQueue(staffId, false);
            } else {
                log.info("客服会话计数-1成功: staffId={}", staffId);
            }
        } catch (Exception e) {
            log.error("客服会话计数-1异常，加入 Redis 重试队列: staffId={}, error={}", staffId, e.getMessage());
            addToRetryQueue(staffId, false);
        }
    }

    /** 写入 Redis 重试队列（Hash 结构，field=staffId，value 记录增量方向与重试次数） */
    private void addToRetryQueue(Long staffId, boolean isIncrement) {
        String field = String.valueOf(staffId);
        String existing = (String) stringRedisTemplate.opsForHash().get(RETRY_QUEUE_KEY, field);
        int retryCount = 0;
        boolean inc = isIncrement;
        if (existing != null) {
            String[] parts = existing.split(":");
            inc = "inc".equals(parts[0]);
            try {
                retryCount = Integer.parseInt(parts[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        retryCount++;
        stringRedisTemplate.opsForHash().put(RETRY_QUEUE_KEY, field, (inc ? "inc:" : "dec:") + retryCount);
        log.info("已加入 Redis 重试队列: staffId={}, isIncrement={}, retryCount={}/{}", staffId, inc, retryCount, MAX_RETRIES);
    }

    /**
     * 定时重试任务（每30秒）。SETNX 分布式锁保证多 chat 实例下仅一个实例消费重试队列，
     * 避免重复下发计数导致多实例各自消费的不一致。
     */
    @Scheduled(fixedDelay = 30000)
    public void processRetryQueue() {
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(RETRY_LOCK_KEY, "1", LOCK_EXPIRE_SECONDS, TimeUnit.SECONDS);
        if (locked == null || !locked) {
            return;
        }
        try {
            Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(RETRY_QUEUE_KEY);
            if (entries == null || entries.isEmpty()) {
                return;
            }
            log.info("开始处理 Redis 重试队列，当前大小: {}", entries.size());
            for (Map.Entry<Object, Object> entry : entries.entrySet()) {
                Long staffId = parseLong(entry.getKey());
                if (staffId == null) {
                    continue;
                }
                String[] parts = String.valueOf(entry.getValue()).split(":");
                boolean isIncrement = "inc".equals(parts[0]);
                int retryCount = 0;
                try {
                    retryCount = Integer.parseInt(parts[1]);
                } catch (NumberFormatException ignored) {
                }

                if (retryCount > MAX_RETRIES) {
                    log.error("【告警】会话计数同步失败次数达到上限，转入死信队列等待人工处理: staffId={}, isIncrement={}, retryCount={}", staffId, isIncrement, retryCount);
                    // 死信持久化（建议-4）：原实现直接 delete 丢数据，导致"确实失败且重试到头"的计数偏差永久丢失。
                    // 转存死信 Hash 保留失败现场，供人工或后续对账流程修正偏差。
                    stringRedisTemplate.opsForHash().put(DEAD_LETTER_KEY, String.valueOf(staffId),
                            (isIncrement ? "inc" : "dec") + ":" + retryCount + ":" + System.currentTimeMillis());
                    stringRedisTemplate.opsForHash().delete(RETRY_QUEUE_KEY, String.valueOf(staffId));
                    continue;
                }

                try {
                    Result<Void> result = isIncrement
                            ? staffFeignClient.incrementSessionCount(staffId)
                            : staffFeignClient.decrementSessionCount(staffId);
                    if (result != null && (result.getCode() == 200 || result.getCode() == 0)) {
                        log.info("重试成功，移出队列: staffId={}, isIncrement={}, retryCount={}", staffId, isIncrement, retryCount);
                        stringRedisTemplate.opsForHash().delete(RETRY_QUEUE_KEY, String.valueOf(staffId));
                    } else {
                        stringRedisTemplate.opsForHash().put(RETRY_QUEUE_KEY, String.valueOf(staffId), (isIncrement ? "inc:" : "dec:") + (retryCount + 1));
                        log.warn("重试失败，继续等待: staffId={}, isIncrement={}, retryCount={}/{}", staffId, isIncrement, retryCount + 1, MAX_RETRIES);
                    }
                } catch (Exception e) {
                    stringRedisTemplate.opsForHash().put(RETRY_QUEUE_KEY, String.valueOf(staffId), (isIncrement ? "inc:" : "dec:") + (retryCount + 1));
                    log.error("重试异常: staffId={}, isIncrement={}, retryCount={}/{}, error={}", staffId, isIncrement, retryCount + 1, MAX_RETRIES, e.getMessage());
                }
            }
            log.info("Redis 重试队列处理完成");
        } finally {
            // 释放分布式锁（正常结束才删；锁本身 30s 过期兜底防死锁）
            stringRedisTemplate.delete(RETRY_LOCK_KEY);
        }
    }

    /**
     * 每小时全量核对：检查 Redis 重试队列是否仍有堆积（即计数同步未达成），
     * 有堆积则告警，由人工/后续 I6 流程介入修正偏差（创新 I6 的兜底核对入口）。
     */
    @Scheduled(fixedDelay = 3600000)
    public void reconcileCountsHourly() {
        long size = getRetryQueueSize();
        long deadLetters = getDeadLetterSize();
        // 死信非空说明存在"重试到头仍失败"的计数偏差，必须显式告警而非静默（建议-4）
        if (deadLetters > 0) {
            log.error("【每小时全量核对】死信队列有 {} 条计数同步任务已超重试上限永久失败，" +
                    "客服会话计数存在偏差，请人工核对 scs:staff:count:deadletter 并修正 staff 计数", deadLetters);
        }
        if (size > 0) {
            log.warn("【每小时全量核对】重试队列仍有 {} 条未同步，可能存在客服会话计数偏差，建议检查 staff 服务连通性", size);
        } else if (deadLetters == 0) {
            log.info("【每小时全量核对】重试队列为空，各客服会话计数一致 ✅");
        }
    }

    /** 获取重试队列大小（供监控接口使用） */
    public int getRetryQueueSize() {
        Long size = stringRedisTemplate.opsForHash().size(RETRY_QUEUE_KEY);
        return size == null ? 0 : size.intValue();
    }

    /** 获取死信队列大小（供监控接口使用，建议-4） */
    public int getDeadLetterSize() {
        Long size = stringRedisTemplate.opsForHash().size(DEAD_LETTER_KEY);
        return size == null ? 0 : size.intValue();
    }

    private Long parseLong(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
