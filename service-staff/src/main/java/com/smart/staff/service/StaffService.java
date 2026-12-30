package com.smart.staff.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.staff.entity.Staff;

import java.util.List;
import java.util.Map;

/**
 * 客服人员服务接口
 */
public interface StaffService extends IService<Staff> {

    /**
     * 添加客服
     */
    boolean addStaff(Staff staff);

    /**
     * 更新客服信息
     */
    boolean updateStaff(Staff staff);

    /**
     * 删除客服
     */
    boolean deleteStaff(Long id);

    /**
     * 更新在线状态
     */
    boolean updateOnlineStatus(Long id, String onlineStatus);

    /**
     * 更新自动接单开关：true-开启系统自动分配；false-仅手动从队列接待。
     */
    boolean updateAutoAccept(Long id, Boolean autoAccept);

    /**
     * 客服心跳上报：刷新 last_heartbeat，不改变 online_status 本身。
     *
     * <p>之所以不在这里动状态：在线状态始终以客服手动设置为准（见 ChatWorkbench 的说明），
     * 心跳只负责证明「人还在」，最终是否置离线由 expireStaleOnlineStaff() 判定。
     *
     * @return true-已记录心跳；false-账号被禁用，不记录
     */
    boolean heartbeat(Long id);

    /**
     * 将心跳已超时的 online 客服自动置为 offline（由定时任务调用）。
     *
     * <p>只处理 online：busy / away 本身就不可接待，无需再改，
     * 也可避免把客服手动设置的「忙碌」覆盖成「离线」。
     *
     * @return 被自动置离线的客服数量
     */
    int expireStaleOnlineStaff();

    /**
     * 增加当前会话数
     */
    boolean incrementSessionCount(Long id);

    /**
     * 减少当前会话数
     */
    boolean decrementSessionCount(Long id);

    /**
     * 获取在线可用客服列表（I2 动态负载均衡：按加权分数降序）
     */
    List<Staff> getAvailableStaff(String skillGroup);

    /**
     * I2 动态负载均衡：回写客服实时性能指标（平均响应时长/满意度）到 staff 表。
     */
    void updatePerformance(Long id, Double avgResponseTime, Double satisfactionScore);

    /**
     * 分页查询客服列表
     */
    Map<String, Object> listStaff(long current, long size, String keyword, String onlineStatus, String skillGroup);

    /**
     * 更新客服状态（启用/禁用）
     */
    boolean updateStatus(Long id, Integer status);
}