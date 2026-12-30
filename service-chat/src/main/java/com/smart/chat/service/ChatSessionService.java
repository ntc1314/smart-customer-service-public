package com.smart.chat.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smart.chat.entity.ChatSession;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 聊天会话服务接口
 */
public interface ChatSessionService extends IService<ChatSession> {

    /**
     * 创建会话
     *
     * @param forceNew true = 强制新建会话（客户点「重新咨询」）；false = 优先复用 closed 历史会话（客户刷新页面）
     */
    ChatSession createSession(Long customerId, String customerName, String channel, String skillGroup, boolean forceNew);

    /**
     * 更新会话的最后客户消息时间（用于 active 空闲超时判断）
     */
    void updateLastMessageTime(String sessionId);

    /**
     * 关闭会话
     */
    boolean closeSession(String sessionId);

    /** 删除会话及其消息。仅供管理员/客服历史清理使用。 */
    boolean deleteSession(String sessionId);

    /**
     * 分配客服
     */
    boolean assignStaff(String sessionId, Long staffId, String staffName);

    /**
     * 客服主动接管会话
     */
    boolean acceptSession(String sessionId, Long staffId, String staffName);

    /**
     * 会话转人工。
     *
     * <p>两条触发路径共用本方法，通过 source 区分来源；真正「是否自动分配给客服」由
     * 系统配置「客服接入模式」（chat.reception_mode，manual/auto）统一裁决，不再按 source 单独硬编码：
     * <ul>
     *   <li>manual 模式：所有转人工会话进入排队，由客服在工作台点「接待新客户」完成接入；</li>
     *   <li>auto 模式：系统自动派单——AI 转人工且开启确认开关时先向目标客服发确认请求、客服确认后才接入，
     *       其余（AI 关确认 / 手动转人工）直接分配给空闲客服。</li>
     * </ul>
     * 没有可用客服时不再抛异常拒绝，而是保持排队并给出排队位次，
     * 避免客户被直接拒接后无路可走。
     *
     * @param sessionId 会话ID
     * @param source    转人工来源：manual / ai
     * @return 排队/接入结果（含排队位次、接入客服账号等），供前端直接渲染
     */
    Map<String, Object> transferToHuman(String sessionId, String source);

    /**
     * 客服处理 AI 自动转人工的确认请求。
     *
     * @param sessionId  会话ID
     * @param staffId    处理确认的客服ID
     * @param staffName  处理确认的客服姓名
     * @param accepted   true-确认接入；false-拒绝移交，访客继续排队
     */
    Map<String, Object> confirmAiTransfer(String sessionId, Long staffId, String staffName, boolean accepted);

    /**
     * 取消排队：访客主动关闭对话窗口/结束会话时调用，同步清理排队记录，
     * 避免客服工作台残留永远等不到的「僵尸排队客户」。
     */
    boolean cancelQueue(String sessionId);

    /**
     * 获取等待中的会话队列（按进入排队时间升序，先来先服务）。
     * 只包含真正发生过转人工行为的会话，纯 AI 对话会话不在此列。
     */
    List<ChatSession> getWaitingQueue();

    /**
     * 排队会话自动分发：扫描等待队列，有空闲客服则自动分配队首
     */
    void dispatchWaitingQueue();

    /**
     * 获取指定会话的人工排队状态
     */
    Map<String, Object> getQueueStatus(String sessionId);

    /**
     * 获取会话详情
     */
    ChatSession getBySessionId(String sessionId);

    /**
     * 获取客户的会话列表
     */
    List<ChatSession> getSessionsByCustomerId(Long customerId);

    /**
     * 获取客服的会话列表
     */
    List<ChatSession> getSessionsByStaffId(Long staffId);

    /**
     * 分页查询会话列表（type 用于区分 ai / human 会话；customerId 用于水平越权防护；staffId 用于客服仅看自己会话）
     */
    /**
     * 分页查询会话列表。
     *
     * @param readerRole 调用者角色（customer / staff / admin），用于填充每条会话的未读数：
     *                   客户端统计「客服发来的未读」，客服端统计「客户发来的未读」。
     *                   传 null 时按客服口径统计（后台管理视图）。
     */
    Map<String, Object> listSessions(long current, long size, String status, String type, String channel, String keyword, Long customerId, Long staffId, String readerRole);

    /**
     * 获取进行中的会话数
     */
    long getActiveSessionCount();

    /**
     * 按天统计会话数量（用于仪表盘趋势）
     */
    Map<String, Long> getSessionTrend(LocalDate startDate, LocalDate endDate);
}
