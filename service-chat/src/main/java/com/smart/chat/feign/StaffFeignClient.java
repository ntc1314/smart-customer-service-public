package com.smart.chat.feign;

import com.smart.common.vo.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/** 聊天接待与客服并发数同步、转人工时查询可用客服。 */
@FeignClient(name = "service-staff", path = "/staff", fallbackFactory = StaffFeignClientFallbackFactory.class)
public interface StaffFeignClient {

    @PostMapping("/{id}/session-count/increment")
    Result<Void> incrementSessionCount(@PathVariable("id") Long id);

    @PostMapping("/{id}/session-count/decrement")
    Result<Void> decrementSessionCount(@PathVariable("id") Long id);

    /** 查询可用客服（已按当前会话数升序，同技能组优先），转人工分配使用。 */
    @GetMapping("/available")
    Result<List<Map<String, Object>>> getAvailableStaff(@RequestParam(value = "skillGroup", required = false) String skillGroup);

    /** 按ID查询客服档案（含在线状态与会话数），客服手动接管会话时校验是否可接待。 */
    @GetMapping("/{id}")
    Result<Map<String, Object>> getStaffById(@PathVariable("id") Long id);

    /** I2 动态负载均衡：chat 服务每小时统计后回写客服性能指标（平均响应时长/满意度）。 */
    @PostMapping("/{id}/performance")
    Result<Void> updatePerformance(@PathVariable("id") Long id,
                                   @RequestParam("avgResponseTime") Double avgResponseTime,
                                   @RequestParam("satisfactionScore") Double satisfactionScore);

    /** #10 服务时间查询：非服务时间客户侧展示营业时间并允许留言。 */
    @GetMapping("/schedules/internal/service-status")
    Result<Map<String, Object>> getServiceStatus();
}
