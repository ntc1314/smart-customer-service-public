package com.smart.customer.controller;

import com.smart.common.vo.Result;
import com.smart.customer.entity.Customer;
import com.smart.customer.service.CustomerService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 客户管理控制器
 */
@RestController
@RequestMapping("/customer")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService customerService;

    /**
     * 分页查询客户列表
     */
    @GetMapping
    public Result<Map<String, Object>> listCustomers(
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String source) {
        requireStaffOrAdmin(role);
        return Result.success(customerService.listCustomers(current, size, keyword, source));
    }

    /**
     * 根据ID获取客户详情
     */
    @GetMapping("/{id}")
    public Result<Customer> getCustomerById(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        if ("customer".equalsIgnoreCase(role)) {
            // 客户只能查询自己的档案，强制使用 token 中的用户 ID，避免脏 ID 误判与越权
            if (userId == null) {
                throw new com.smart.common.exception.BusinessException(403, "缺少客户身份");
            }
            // V25 修复脱钩后：新注册档案 id 为雪花 ID，不再等于 sys_user.id，须按 user_id 查
            Customer own = customerService.lambdaQuery()
                    .eq(Customer::getUserId, Long.valueOf(userId)).one();
            if (own == null) {
                throw new com.smart.common.exception.BusinessException(404, "客户档案不存在");
            }
            return Result.success(own);
        }
        return Result.success(customerService.getById(id));
    }

    /**
     * 根据手机号查询客户
     */
    @GetMapping("/phone/{phone}")
    public Result<Customer> getCustomerByPhone(@PathVariable String phone) {
        // 手机号查询属于客服/管理员客户检索能力。
        return Result.success(customerService.getByPhone(phone));
    }

    /**
     * 根据邮箱查询客户
     */
    @GetMapping("/email/{email}")
    public Result<Customer> getCustomerByEmail(@PathVariable String email) {
        return Result.success(customerService.getByEmail(email));
    }

    /**
     * 批量根据ID获取客户档案（内部跨服务调用，供工单等补全客户信息，避免 N+1）
     */
    @GetMapping("/batch")
    public Result<List<Map<String, Object>>> getCustomersByIds(@RequestParam List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Result.success(List.of());
        }
        return Result.success(customerService.getCustomersByIds(ids));
    }

    /**
     * 新增客户
     */
    @PostMapping
    public Result<Void> addCustomer(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @Valid @RequestBody Customer customer) {
        if ("customer".equalsIgnoreCase(role)) {
            if (userId == null) throw new com.smart.common.exception.BusinessException(403, "缺少客户身份");
            Long accountId = Long.valueOf(userId);
            customer.setUserId(accountId);
            // 客户档案主键与登录账号解耦，重试时按 user_id 幂等定位，而不是假定两个 ID 相等。
            Customer existing = customerService.lambdaQuery()
                    .eq(Customer::getUserId, accountId).one();
            if (existing != null) {
                customer.setId(existing.getId());
            }
        }
        // 注册请求支持重试：同一个系统用户已有档案时更新，避免重复手机号/邮箱导致半注册状态。
        if (customer.getId() != null && customerService.getById(customer.getId()) != null) {
            customerService.updateCustomer(customer);
            return Result.success("客户档案已更新", null);
        }
        customerService.addCustomer(customer);
        return Result.success("添加客户成功", null);
    }

    /**
     * 更新客户信息
     */
    @PutMapping("/{id}")
    public Result<Void> updateCustomer(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody Customer customer) {
        if ("customer".equalsIgnoreCase(role)) {
            // 客户只能修改自己的档案，强制使用 token 中的用户 ID，避免脏 ID 误判与越权
            if (userId == null) {
                throw new com.smart.common.exception.BusinessException(403, "缺少客户身份");
            }
            // V25 修复脱钩后：档案 id 为雪花 ID，须按 user_id 定位本人档案
            Customer own = customerService.lambdaQuery()
                    .eq(Customer::getUserId, Long.valueOf(userId)).one();
            if (own == null) {
                throw new com.smart.common.exception.BusinessException(404, "客户档案不存在");
            }
            customer.setId(own.getId());
            customer.setUserId(own.getUserId());
        } else {
            customer.setId(id);
        }
        customerService.updateCustomer(customer);
        return Result.success("更新客户成功", null);
    }

    /**
     * 删除客户
     */
    @DeleteMapping("/{id}")
    public Result<Void> deleteCustomer(@PathVariable Long id) {
        customerService.removeById(id);
        return Result.success("删除客户成功", null);
    }

    /**
     * 搜索客户（模糊查询）
     */
    @GetMapping("/search")
    public Result<Map<String, Object>> searchCustomers(
            @RequestParam @NotBlank(message = "搜索关键词不能为空") String keyword,
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size) {
        return Result.success(customerService.listCustomers(current, size, keyword, null));
    }
    @GetMapping("/tags")
    public Result<List<String>> getTags() {
        return Result.success(customerService.list().stream().map(Customer::getSource)
                .filter(source -> source != null && !source.isBlank()).distinct().sorted().collect(Collectors.toList()));
    }

    @GetMapping("/stats")
    public Result<Map<String, Object>> getStats() {
        List<Customer> customers = customerService.list();
        Map<String, Long> sourceDistribution = customers.stream()
                .filter(customer -> customer.getSource() != null && !customer.getSource().isBlank())
                .collect(Collectors.groupingBy(Customer::getSource, Collectors.counting()));
        return Result.success(Map.of("total", customers.size(), "sourceDistribution", sourceDistribution));
    }

    private void requireStaffOrAdmin(String role) {
        if (!"admin".equalsIgnoreCase(role) && !"staff".equalsIgnoreCase(role)) {
            throw new com.smart.common.exception.BusinessException(403, "仅管理员或客服可访问客户管理");
        }
    }
}
