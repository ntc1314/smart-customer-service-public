package com.smart.staff.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import com.smart.staff.entity.Staff;
import com.smart.staff.feign.AuthFeignClient;
import com.smart.staff.mapper.StaffMapper;
import com.smart.staff.service.StaffService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 客服人员服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StaffServiceImpl extends ServiceImpl<StaffMapper, Staff> implements StaffService {

    private final AuthFeignClient authFeignClient;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean addStaff(Staff staff) {
        // 客服档案必须绑定已存在的 staff 登录账号，避免直接调用 /staff 产生孤儿档案。
        if (staff.getUserId() == null) {
            throw new BusinessException(400, "客服档案必须关联系统用户");
        }
        Result<Map<String, Object>> authUser = authFeignClient.getUserById(staff.getUserId());
        if (authUser == null || (authUser.getCode() != 200 && authUser.getCode() != 0)
                || authUser.getData() == null) {
            throw new BusinessException(400, "关联的系统用户不存在或认证服务不可用");
        }
        Map<String, Object> authData = authUser.getData();
        String role = String.valueOf(authData.getOrDefault("role", ""));
        if (!"staff".equalsIgnoreCase(role)) {
            throw new BusinessException(400, "客服档案只能关联 staff 角色账号");
        }
        String authUsername = String.valueOf(authData.getOrDefault("username", ""));
        if (StringUtils.hasText(staff.getUsername()) && StringUtils.hasText(authUsername)
                && !staff.getUsername().equals(authUsername)) {
            throw new BusinessException(400, "客服档案用户名必须与系统用户一致");
        }

        // 检查用户名是否已存在
        LambdaQueryWrapper<Staff> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Staff::getUsername, staff.getUsername());
        if (this.count(wrapper) > 0) {
            throw new BusinessException("用户名已存在");
        }

        // 设置默认值
        if (staff.getStatus() == null) {
            staff.setStatus(CommonConst.STATUS_ENABLED);
        }
        if (staff.getMaxSessionCount() == null) {
            staff.setMaxSessionCount(10);
        }
        if (staff.getCurrentSessionCount() == null) {
            staff.setCurrentSessionCount(0);
        }
        if (staff.getOnlineStatus() == null) {
            staff.setOnlineStatus(CommonConst.ONLINE_STATUS_OFFLINE);
        }
        // 自动接单默认开启：客服默认参与系统自动分配，想自己挑再关
        if (staff.getAutoAccept() == null) {
            staff.setAutoAccept(true);
        }

        // 防御：新增时主键一律自增，忽略前端误传的 id（否则带主键插入会直接主键冲突）
        staff.setId(null);

        boolean result = this.save(staff);
        log.info("添加客服成功: username={}", staff.getUsername());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateStaff(Staff staff) {
        Staff existStaff = this.getById(staff.getId());
        if (existStaff == null) {
            throw new BusinessException("客服不存在");
        }

        // 关联账号是身份边界，编辑客服资料时禁止清空或改绑 user_id。
        staff.setUserId(existStaff.getUserId());

        // 不允许通过此方法修改当前会话数
        staff.setCurrentSessionCount(null);
        staff.setCreateTime(null);

        boolean result = this.updateById(staff);
        log.info("更新客服成功: id={}", staff.getId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteStaff(Long id) {
        Staff staff = this.getById(id);
        if (staff == null) {
            throw new BusinessException("客服不存在");
        }

        if (staff.getCurrentSessionCount() != null && staff.getCurrentSessionCount() > 0) {
            throw new BusinessException("该客服当前有进行中的会话，无法删除");
        }

        boolean result = this.removeById(id);
        log.info("删除客服成功: id={}", id);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateOnlineStatus(Long id, String onlineStatus) {
        Staff staff = this.getById(id);
        if (staff == null) {
            throw new BusinessException("客服不存在");
        }

        // 验证状态值：online 空闲可接待；busy 忙碌、away 离开、offline 离线均不可接待
        if (!CommonConst.ONLINE_STATUS_ONLINE.equals(onlineStatus)
                && !CommonConst.ONLINE_STATUS_OFFLINE.equals(onlineStatus)
                && !CommonConst.ONLINE_STATUS_BUSY.equals(onlineStatus)
                && !CommonConst.ONLINE_STATUS_AWAY.equals(onlineStatus)) {
            throw new BusinessException("无效的在线状态");
        }

        LambdaUpdateWrapper<Staff> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Staff::getId, id)
                .set(Staff::getOnlineStatus, onlineStatus);
        return this.update(updateWrapper);
    }

    @Override
    public boolean updateAutoAccept(Long id, Boolean autoAccept) {
        Staff staff = this.getById(id);
        if (staff == null) {
            throw new BusinessException("客服不存在");
        }
        LambdaUpdateWrapper<Staff> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Staff::getId, id)
                .set(Staff::getAutoAccept, autoAccept != null && autoAccept);
        return this.update(updateWrapper);
    }

    @Override
    public boolean heartbeat(Long id) {
        Staff staff = this.getById(id);
        if (staff == null) {
            throw new BusinessException("客服不存在");
        }
        // 账号被禁用时不记录心跳，避免禁用账号仍能被判为在线
        if (!CommonConst.STATUS_ENABLED.equals(staff.getStatus())) {
            return false;
        }

        LambdaUpdateWrapper<Staff> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Staff::getId, id)
                .set(Staff::getLastHeartbeat, LocalDateTime.now());
        return this.update(updateWrapper);
    }

    @Override
    public int expireStaleOnlineStaff() {
        LocalDateTime expirePoint = LocalDateTime.now()
                .minusSeconds(CommonConst.STAFF_HEARTBEAT_TIMEOUT_SECONDS);

        LambdaUpdateWrapper<Staff> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Staff::getOnlineStatus, CommonConst.ONLINE_STATUS_ONLINE)
                // last_heartbeat 为 NULL：从未上报过心跳（老数据或前端未更新），同样视为已离开
                .and(w -> w.isNull(Staff::getLastHeartbeat)
                        .or().lt(Staff::getLastHeartbeat, expirePoint))
                .set(Staff::getOnlineStatus, CommonConst.ONLINE_STATUS_OFFLINE);

        // update 无实体、只带 set 子句时返回影响行数
        return baseMapper.update(null, updateWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean incrementSessionCount(Long id) {
        Staff staff = this.getById(id);
        if (staff == null) {
            throw new BusinessException("客服不存在");
        }

        if (staff.getCurrentSessionCount() >= staff.getMaxSessionCount()) {
            throw new BusinessException("客服会话数已达上限");
        }

        // 将上限条件放进 UPDATE，避免并发接入时先检查后更新导致超过最大会话数。
        // 同时刷新「最近分配时间」，供排队分配时挑空闲等待最久的客服。
        LambdaUpdateWrapper<Staff> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Staff::getId, id)
                .apply("current_session_count < max_session_count")
                .setSql("current_session_count = current_session_count + 1")
                .set(Staff::getLastAssignTime, LocalDateTime.now());
        boolean updated = this.update(updateWrapper);
        if (!updated) {
            throw new BusinessException("客服会话数已达上限");
        }
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean decrementSessionCount(Long id) {
        Staff staff = this.getById(id);
        if (staff == null) {
            throw new BusinessException("客服不存在");
        }

        if (staff.getCurrentSessionCount() <= 0) {
            return true;
        }

        LambdaUpdateWrapper<Staff> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Staff::getId, id)
                .setSql("current_session_count = current_session_count - 1");
        return this.update(updateWrapper);
    }

    /**
     * 查询可接待的人工客服。
     *
     * <p>「可接待」的判定：登录状态为 online（空闲）且心跳未过期。
     * 忙碌 busy / 离开 away / 离线 offline 的客服即便账号在线，也不计入可用人工池。
     * 心跳过期说明客服已经关闭页面或断网，这里直接排除，不必等定时任务把状态改成 offline。
     * 同时要求当前接待数未达上限，避免把会话塞给已经接满的客服。
     *
     * <p>排序规则（多客服时的分配优先级）：
     * 先按当前接待数升序（越空闲越优先），再按最近分配时间升序
     * ——同样空闲时，等待时间最长的客服优先接待，避免总是同一个人接客。
     */
    @Override
    public List<Staff> getAvailableStaff(String skillGroup) {
        LocalDateTime heartbeatExpirePoint = LocalDateTime.now()
                .minusSeconds(CommonConst.STAFF_HEARTBEAT_TIMEOUT_SECONDS);

        LambdaQueryWrapper<Staff> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Staff::getStatus, CommonConst.STATUS_ENABLED)
                .eq(Staff::getOnlineStatus, CommonConst.ONLINE_STATUS_ONLINE)
                // 未上报过心跳（NULL）的老数据同样视为不可接待
                .and(w -> w.isNull(Staff::getLastHeartbeat)
                        .or().ge(Staff::getLastHeartbeat, heartbeatExpirePoint));

        if (StringUtils.hasText(skillGroup)) {
            wrapper.eq(Staff::getSkillGroup, skillGroup);
        }

        wrapper.apply("current_session_count < max_session_count");

        // I2 动态负载均衡：调度分 = 权重 × 剩余接待容量，降序优先；
        // 同分再按当前会话数升序兜底。乘剩余容量可避免纯贪心总挑同一人、
        // 把高权重但接近满载的客服撑爆，空闲客服获得合理分流。
        // 权重公式 weight = (1 / avgResponseTime) * satisfactionScore（见 computeLoadWeight）。
        List<Staff> staffList = this.list(wrapper);
        staffList.sort((a, b) -> {
            double sa = computeDispatchScore(a);
            double sb = computeDispatchScore(b);
            if (Math.abs(sa - sb) > 1e-9) {
                return Double.compare(sb, sa); // 降序：调度分高优先
            }
            int ca = a.getCurrentSessionCount() == null ? 0 : a.getCurrentSessionCount();
            int cb = b.getCurrentSessionCount() == null ? 0 : b.getCurrentSessionCount();
            return Integer.compare(ca, cb); // 同分按负载升序
        });
        return staffList;
    }

    /**
     * I2 调度分：权重 × 剩余接待容量。
     * 纯贪心只按权重会总挑同一人、把高权重但快满的客服撑爆；
     * 乘剩余容量后，权重略低但很空闲的客服也能获得合理分流。
     */
    static double computeDispatchScore(Staff s) {
        double weight = computeLoadWeight(s);
        int max = (s.getMaxSessionCount() != null) ? s.getMaxSessionCount() : 0;
        int cur = (s.getCurrentSessionCount() != null) ? s.getCurrentSessionCount() : 0;
        int remain = Math.max(0, max - cur);
        return weight * remain;
    }

    /**
     * I2 动态负载均衡加权分数：响应越快、满意度越高，权重越大。
     * weight = (1 / avgResponseTime) × satisfactionScore
     */
    /** I2 动态负载均衡加权分数：纯函数（只依赖入参 s），可独立单测 */
    static double computeLoadWeight(Staff s) {
        double resp = (s.getAvgResponseTime() != null) ? s.getAvgResponseTime() : 30.0;
        if (resp <= 0) resp = 30.0;
        double sat = (s.getSatisfactionScore() != null) ? s.getSatisfactionScore() : 3.0;
        if (sat < 0) sat = 0;
        return (1.0 / resp) * sat;
    }

    @Override
    public void updatePerformance(Long id, Double avgResponseTime, Double satisfactionScore) {
        if (id == null) {
            return;
        }
        Staff staff = this.getById(id);
        if (staff == null) {
            return;
        }
        Staff update = new Staff();
        update.setId(id);
        if (avgResponseTime != null) {
            update.setAvgResponseTime(Math.max(0.1, avgResponseTime));
        }
        if (satisfactionScore != null) {
            double sat = satisfactionScore;
            if (sat < 0) sat = 0;
            if (sat > 5) sat = 5;
            update.setSatisfactionScore(sat);
        }
        this.updateById(update);
    }

    @Override
    public Map<String, Object> listStaff(long current, long size, String keyword, String onlineStatus, String skillGroup) {
        Page<Staff> page = new Page<>(current, size);
        LambdaQueryWrapper<Staff> wrapper = new LambdaQueryWrapper<>();

        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(Staff::getUsername, keyword)
                    .or().like(Staff::getRealName, keyword)
                    .or().like(Staff::getPhone, keyword));
        }
        if (StringUtils.hasText(onlineStatus)) {
            wrapper.eq(Staff::getOnlineStatus, onlineStatus);
        }
        if (StringUtils.hasText(skillGroup)) {
            wrapper.eq(Staff::getSkillGroup, skillGroup);
        }

        wrapper.orderByDesc(Staff::getCreateTime);
        Page<Staff> result = this.page(page, wrapper);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateStatus(Long id, Integer status) {
        Staff staff = this.getById(id);
        if (staff == null) {
            throw new BusinessException("客服不存在");
        }

        // 记录原状态，用于回滚
        Integer oldStatus = staff.getStatus();

        // 更新staff表状态
        LambdaUpdateWrapper<Staff> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(Staff::getId, id)
                .set(Staff::getStatus, status);
        boolean result = this.update(updateWrapper);

        if (result && staff.getUserId() != null) {
            try {
                // 同步到认证服务
                Result<Void> authResult = authFeignClient.updateUserStatus(staff.getUserId(), status);
                if (authResult == null || (authResult.getCode() != 200 && authResult.getCode() != 0)) {
                    log.error("同步账号状态失败，执行回滚: userId={}, status={} -> {}, result={}",
                            staff.getUserId(), oldStatus, status,
                            authResult != null ? authResult.getMessage() : "null");

                    // 回滚staff表状态
                    LambdaUpdateWrapper<Staff> rollbackWrapper = new LambdaUpdateWrapper<>();
                    rollbackWrapper.eq(Staff::getId, id)
                            .set(Staff::getStatus, oldStatus);
                    this.update(rollbackWrapper);

                    throw new BusinessException("认证服务暂时不可用，状态更新失败");
                }

                // 如果是禁用状态，同时设置为离线
                if (status == CommonConst.STATUS_DISABLED) {
                    updateOnlineStatus(id, CommonConst.ONLINE_STATUS_OFFLINE);
                }
            } catch (BusinessException e) {
                // 重新抛出业务异常
                throw e;
            } catch (Exception e) {
                log.error("调用auth服务异常，执行回滚: userId={}, status={} -> {}, error={}",
                        staff.getUserId(), oldStatus, status, e.getMessage());

                // 回滚staff表状态
                LambdaUpdateWrapper<Staff> rollbackWrapper = new LambdaUpdateWrapper<>();
                rollbackWrapper.eq(Staff::getId, id)
                        .set(Staff::getStatus, oldStatus);
                this.update(rollbackWrapper);

                throw new BusinessException("认证服务暂时不可用，状态更新失败");
            }
        }
        return result;
    }
}
