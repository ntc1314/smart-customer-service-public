package com.smart.auth.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.auth.entity.SysUser;

import java.util.List;
import java.util.Map;

/**
 * 系统用户服务接口
 */
public interface SysUserService extends IService<SysUser> {

    /**
     * 用户登录
     *
     * @param username 用户名
     * @param password 密码
     * @return token 和用户信息
     */
    Map<String, Object> login(String username, String password);

    /**
     * 用户注册
     *
     * @param user 用户信息
     * @return 是否成功
     */
    boolean register(SysUser user);

    /**
     * 根据用户名查询用户
     *
     * @param username 用户名
     * @return 用户信息
     */
    SysUser getByUsername(String username);

    /**
     * 修改密码
     *
     * @param userId      用户ID
     * @param oldPassword 旧密码
     * @param newPassword 新密码
     * @return 是否成功
     */
    boolean changePassword(Long userId, String oldPassword, String newPassword);

    /** 通过账号资料核验后重置密码（未登录流程）。 */
    boolean resetPassword(String username, String phone, String email, String newPassword);

    /**
     * 管理员强制重置指定用户密码（无需旧密码，仅允许管理员调用）。
     *
     * @param userId      用户ID
     * @param newPassword 新密码
     * @return 是否成功
     */
    /** 管理员重置密码（方案B：生成临时密码+强制首次改密），返回明文临时密码 */
    String resetPasswordByAdmin(Long userId);

    /**
     * 更新用户状态
     *
     * @param userId 用户ID
     * @param status 状态
     * @return 是否成功
     */
    boolean updateStatus(Long userId, Integer status);

    /**
     * 获取所有用户列表
     *
     * @param current 当前页
     * @param size    每页大小
     * @param role    角色筛选
     * @return 分页结果
     */
    Map<String, Object> listUsers(long current, long size, String role);
}
