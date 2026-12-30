package com.smart.chat.service.impl;

import cn.hutool.core.lang.UUID;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smart.chat.entity.ChatMessage;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.mapper.ChatSessionMapper;
import com.smart.chat.feign.CustomerFeignClient;
import com.smart.chat.feign.StaffFeignClient;
import com.smart.chat.service.ChatSessionService;
import com.smart.chat.service.ChatMessageService;
import com.smart.chat.service.StaffCountSyncService;
import com.smart.chat.service.TransferConfigService;
import com.smart.chat.websocket.ChatWebSocketHandler;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 聊天会话服务实现
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class ChatSessionServiceImpl extends ServiceImpl<ChatSessionMapper, ChatSession> implements ChatSessionService {

    private final StaffFeignClient staffFeignClient;
    private final CustomerFeignClient customerFeignClient;
    private final ChatMessageService chatMessageService;
    private final StaffCountSyncService staffCountSyncService;
    private final TransferConfigService transferConfigService;

    /**
     * 延迟注入：ChatSessionService 与 ChatWebSocketHandler 相互依赖，
     * 构造器注入会形成循环依赖导致启动失败，用 @Lazy 打破。
     * 仅用于转人工时向客服推送确认请求。
     */
    @Lazy
    @Autowired
    private ChatWebSocketHandler chatWebSocketHandler;

    /** 人工接入成功时向访客展示的固定文案，必须携带接入客服账号 */
    private static final String HUMAN_CONNECTED_TEMPLATE = "人工客服已接入，请开始对话【客服账号：%s】";

    /** 无可用客服时的排队提示 */
    private static final String NO_STAFF_QUEUE_MESSAGE = "当前暂无空闲人工客服，请耐心排队等待";

    /**
     * 访客断开连接后判定「已离开」的宽限期：给刷新页面、网络闪断留出重连时间，
     * 超过该时长仍无任何连接订阅该会话，才清理其排队记录。
     * 复查建议结合前端重连节奏适当调大（60s→90s），减少误清排队记录。
     */
    private static final long VISITOR_LEAVE_GRACE_MILLIS = 90_000L;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatSession createSession(Long customerId, String customerName, String channel, String skillGroup, boolean forceNew) {
        // 非强制新建时，优先复用最近的 closed 历史会话（客户刷新页面场景），
        // 避免刷新页面产生新的 waiting 会话给客服造成"新客户排队"的错觉。
        if (!forceNew) {
            ChatSession existing = findReusableSession(customerId);
            if (existing != null) {
                log.info("复用历史会话: sessionId={}, customerId={}, status={}",
                        existing.getSessionId(), customerId, existing.getStatus());
                return existing;
            }
        }

        ChatSession session = new ChatSession();
        session.setSessionId(UUID.fastUUID().toString(true));
        session.setCustomerId(customerId);
        session.setCustomerName(customerName);
        session.setChannel(channel != null ? channel : "web");
        session.setSkillGroup(skillGroup);
        session.setType(CommonConst.SESSION_TYPE_AI);
        session.setStatus(CommonConst.SESSION_STATUS_WAITING);
        session.setLastMessageTime(LocalDateTime.now());

        this.save(session);
        log.info("创建聊天会话: sessionId={}, customerId={}, forceNew={}", session.getSessionId(), customerId, forceNew);
        return session;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean closeSession(String sessionId) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }

        if (CommonConst.SESSION_STATUS_CLOSED.equals(session.getStatus())) {
            throw new BusinessException("会话已关闭");
        }

        LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(ChatSession::getSessionId, sessionId)
                .set(ChatSession::getStatus, CommonConst.SESSION_STATUS_CLOSED)
                .set(ChatSession::getEndTime, LocalDateTime.now())
                // 同步清理排队痕迹：会话结束后不应残留在客服工作台的排队列表中
                .set(ChatSession::getQueuedAt, null)
                .set(ChatSession::getPendingStaffId, null);

        boolean result = this.update(updateWrapper);
        if (result) {
            releaseStaffSlot(session.getStaffId());
            log.info("关闭聊天会话: sessionId={}", sessionId);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteSession(String sessionId) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }
        chatMessageService.deleteBySessionId(sessionId);
        boolean result = this.removeById(session.getId());
        if (result) {
            releaseStaffSlot(session.getStaffId());
            log.info("删除聊天会话及消息: sessionId={}", sessionId);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean assignStaff(String sessionId, Long staffId, String staffName) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }

        // 严格校验：直接分配（如管理员强制分配、转接）时，目标客服必须已登录且状态空闲、未达上限，
        // 避免绕过可用客服筛选把会话塞给忙碌/离开/离线客服。
        // 客服服务不可用时同样拒绝分配——宁可让访客继续排队，也不能接入状态未知的客服。
        Map<String, Object> staff = requireReceptionReadyStaff(staffId);
        String staffAccount = resolveStaffAccount(staff, staffName);

        LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(ChatSession::getSessionId, sessionId)
                .set(ChatSession::getStaffId, staffId)
                .set(ChatSession::getStaffName, staffName)
                .set(ChatSession::getStaffAccount, staffAccount)
                .set(ChatSession::getType, CommonConst.SESSION_TYPE_HUMAN)
                .set(ChatSession::getStatus, CommonConst.SESSION_STATUS_ACTIVE)
                .set(ChatSession::getPendingStaffId, null)
                .set(ChatSession::getQueuedAt, null);

        boolean result = this.update(updateWrapper);
        if (result) {
            if (session.getStaffId() != null && !session.getStaffId().equals(staffId)) {
                releaseStaffSlot(session.getStaffId());
            }
            if (session.getStaffId() == null || !session.getStaffId().equals(staffId)) {
                reserveStaffSlot(staffId);
            }
            log.info("分配客服: sessionId={}, staffId={}", sessionId, staffId);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean acceptSession(String sessionId, Long staffId, String staffName) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }

        String currentStatus = session.getStatus();
        // 幂等：同一客服重复接管「已属于自己」的会话，直接返回成功，避免重复点击报错 / 重复占用接待名额。
        if (CommonConst.SESSION_STATUS_ACTIVE.equals(currentStatus)
                && session.getStaffId() != null && session.getStaffId().equals(staffId)) {
            return true;
        }
        // 仅允许接管「排队中」的会话，不再放行 ACTIVE。
        // 放行 ACTIVE 是两客服并发抢接同一排队会话时「双双更新成功 + 接待计数被重复扣减」的竞态根因；
        // 这里收紧后，配合下方 update 的 status 乐观锁，第二个接手者会被明确拒绝。
        if (!CommonConst.SESSION_STATUS_WAITING.equals(currentStatus)) {
            throw new BusinessException("当前会话状态不允许接管");
        }

        // 严格校验：客服必须「已登录且状态空闲」且未达接待上限才能接入。
        // 这里不再做降级放行——客服服务抖动时若放行，忙碌/离线的客服也会被算作已接入，
        // 正是「客服忙碌却显示人工已接入」这个 BUG 的成因。
        Map<String, Object> staff = requireReceptionReadyStaff(staffId);
        String staffAccount = resolveStaffAccount(staff, staffName);

        LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(ChatSession::getSessionId, sessionId)
                // 乐观锁：仅当会话仍为 WAITING 时才允许转 ACTIVE。
                // 并发抢接时只有一个 update 能命中（返回 1），其余命中 0 行 → result=false
                // → 不会重复执行 reserveStaffSlot，客服接待计数保持正确。
                .eq(ChatSession::getStatus, CommonConst.SESSION_STATUS_WAITING)
                .set(ChatSession::getStaffId, staffId)
                .set(ChatSession::getStaffName, staffName)
                .set(ChatSession::getStaffAccount, staffAccount)
                .set(ChatSession::getType, CommonConst.SESSION_TYPE_HUMAN)
                .set(ChatSession::getStatus, CommonConst.SESSION_STATUS_ACTIVE)
                .set(ChatSession::getPendingStaffId, null)
                .set(ChatSession::getQueuedAt, null);

        boolean result = this.update(updateWrapper);
        if (result) {
            if (session.getStaffId() == null || !session.getStaffId().equals(staffId)) {
                reserveStaffSlot(staffId);
            }
            log.info("客服接管会话: sessionId={}, staffId={}", sessionId, staffId);
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> transferToHuman(String sessionId, String source) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }
        if (CommonConst.SESSION_STATUS_CLOSED.equals(session.getStatus())) {
            throw new BusinessException("会话已结束，无法转人工");
        }
        if (CommonConst.SESSION_TYPE_HUMAN.equals(session.getType())
                && CommonConst.SESSION_STATUS_ACTIVE.equals(session.getStatus())) {
            throw new BusinessException("已由人工客服接待，无需重复转接");
        }

        String transferSource = CommonConst.TRANSFER_SOURCE_AI.equalsIgnoreCase(source)
                ? CommonConst.TRANSFER_SOURCE_AI
                : CommonConst.TRANSFER_SOURCE_MANUAL;

        // 1) 标记「申请人工服务」并进入人工排队队列
        //    这是会话进入排队列表的唯一入口：纯 AI 对话会话永远不会走到这里。
        markQueuedForHuman(session, transferSource);

        // 1.5) AI 转人工：生成一句话转接摘要，供客服一眼了解上下文（不依赖真实 LLM，
        // 用最近消息启发式压缩）。手动转人工不生成（客户自己说清诉求）。
        if (CommonConst.TRANSFER_SOURCE_AI.equals(transferSource)) {
            String summary = buildTransferSummary(sessionId);
            if (summary != null) {
                LambdaUpdateWrapper<ChatSession> summaryWrapper = new LambdaUpdateWrapper<>();
                summaryWrapper.eq(ChatSession::getSessionId, sessionId)
                        .set(ChatSession::getTransferSummary, summary);
                this.update(summaryWrapper);
                session.setTransferSummary(summary);
            }
        }

        // 2) 检索真正可接待的人工客服（忙碌/离开/离线、已达上限、曾拒绝本会话的都不算）
        Map<String, Object> candidate = findAssignableStaff(session);

        // 3) 按来源分流
        if (CommonConst.TRANSFER_SOURCE_MANUAL.equals(transferSource)) {
            // 访客手动转人工：一律排队，由客服在工作台点「接待新客户」接入，不弹确认框、不自动分配
            log.info("访客手动转人工，进入排队等待客服接待: sessionId={}, hasCandidate={}",
                    sessionId, candidate != null);
            return buildTransferResult(sessionId, NO_STAFF_QUEUE_MESSAGE);
        }

        if (candidate == null) {
            log.info("AI转人工：当前无可接待客服，进入排队: sessionId={}", sessionId);
            return buildTransferResult(sessionId, NO_STAFF_QUEUE_MESSAGE);
        }

        Long staffId = parseLongId(candidate.get("id"));
        if (transferConfigService.isAiTransferNeedConfirm()) {
            // 开关开启：先向目标客服发确认请求，客服确认后才真正接入
            markPendingConfirm(sessionId, staffId);
            log.info("AI转人工：等待客服确认 sessionId={}, staffId={}", sessionId, staffId);
            chatWebSocketHandler.broadcastAiTransferConfirm(getBySessionId(sessionId), staffId);
            return buildTransferResult(sessionId, "AI 已为您转接人工客服，请稍候");
        }

        // 开关关闭：直接分配给空闲客服
        String staffName = resolveStaffName(candidate);
        assignStaff(sessionId, staffId, staffName);
        log.info("AI转人工并直接分配客服: sessionId={}, staffId={}", sessionId, staffId);
        return buildTransferResult(sessionId, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirmAiTransfer(String sessionId, Long staffId, String staffName, boolean accepted) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }
        if (!CommonConst.SESSION_STATUS_WAITING.equals(session.getStatus())) {
            throw new BusinessException("该会话已不在排队中，无需处理");
        }

        if (!accepted) {
            // 拒绝移交：访客不分配给该客服，继续留在排队队列；记录拒绝名单避免反复弹窗
            String rejected = appendRejectedStaffId(session.getRejectedStaffIds(), staffId);
            LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(ChatSession::getSessionId, sessionId)
                    .set(ChatSession::getRejectedStaffIds, rejected)
                    .set(ChatSession::getPendingStaffId, null);
            this.update(updateWrapper);
            log.info("客服拒绝AI转人工，访客继续排队: sessionId={}, staffId={}", sessionId, staffId);
            return buildTransferResult(sessionId, NO_STAFF_QUEUE_MESSAGE);
        }

        // 确认接入：接入前重新校验一次客服状态，客服可能已切忙碌或已接满
        boolean acceptedNow = acceptSession(sessionId, staffId, staffName);
        if (!acceptedNow) {
            // status 乐观锁未命中：确认期间该会话已被其他客服接管
            throw new BusinessException("该会话已被其他客服接管，请刷新后重试");
        }
        log.info("客服确认AI转人工并接入: sessionId={}, staffId={}", sessionId, staffId);
        return buildTransferResult(sessionId, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean cancelQueue(String sessionId) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            return false;
        }
        if (!CommonConst.SESSION_STATUS_WAITING.equals(session.getStatus())) {
            return false;
        }

        LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(ChatSession::getSessionId, sessionId)
                .set(ChatSession::getStatus, CommonConst.SESSION_STATUS_CLOSED)
                .set(ChatSession::getQueuedAt, null)
                .set(ChatSession::getPendingStaffId, null)
                .set(ChatSession::getEndTime, LocalDateTime.now());

        boolean result = this.update(updateWrapper);
        if (result) {
            releaseStaffSlot(session.getStaffId());
            log.info("取消排队并清理排队记录: sessionId={}", sessionId);
        }
        return result;
    }

    /**
     * 标记会话为「已申请人工服务」并进入排队队列。
     * 重复转人工时保留原排队时间，避免访客反复点击被挤到队尾。
     */
    private void markQueuedForHuman(ChatSession session, String source) {
        boolean alreadyQueued = CommonConst.SESSION_TYPE_HUMAN.equals(session.getType())
                && CommonConst.SESSION_STATUS_WAITING.equals(session.getStatus());
        LocalDateTime queuedAt = alreadyQueued && session.getQueuedAt() != null
                ? session.getQueuedAt()
                : LocalDateTime.now();

        LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(ChatSession::getSessionId, session.getSessionId())
                .set(ChatSession::getType, CommonConst.SESSION_TYPE_HUMAN)
                .set(ChatSession::getStatus, CommonConst.SESSION_STATUS_WAITING)
                .set(ChatSession::getTransferSource, source)
                .set(ChatSession::getQueuedAt, queuedAt)
                .set(ChatSession::getPendingStaffId, null);
        this.update(updateWrapper);

        session.setType(CommonConst.SESSION_TYPE_HUMAN);
        session.setStatus(CommonConst.SESSION_STATUS_WAITING);
        session.setTransferSource(source);
        session.setQueuedAt(queuedAt);
        session.setPendingStaffId(null);
    }

    /** 记录等待确认的目标客服（此时客服尚未真正接入会话） */
    private void markPendingConfirm(String sessionId, Long staffId) {
        LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(ChatSession::getSessionId, sessionId)
                .set(ChatSession::getPendingStaffId, staffId);
        this.update(updateWrapper);
    }

    /**
     * 启发式生成 AI 转人工的转接摘要（不依赖真实 LLM，适合毕业设计演示）。
     * 取最近若干条消息，统计 AI/客户轮次，以客户最后一条诉求为「意图」拼成一句话，
     * 供客服一眼了解上下文，无需翻阅完整 AI 记录。若后续接入大模型可替换为 AI 摘要。
     */
    private String buildTransferSummary(String sessionId) {
        try {
            List<ChatMessage> msgs = chatMessageService.lambdaQuery()
                    .eq(ChatMessage::getSessionId, sessionId)
                    .orderByAsc(ChatMessage::getCreateTime)
                    .orderByAsc(ChatMessage::getId)
                    .last("LIMIT 30")
                    .list();
            if (msgs == null || msgs.isEmpty()) return null;
            int aiCount = 0;
            int customerCount = 0;
            String lastCustomerMsg = null;
            for (ChatMessage m : msgs) {
                String sender = m.getSenderType() == null ? "" : m.getSenderType().toLowerCase();
                if ("ai".equals(sender)) {
                    aiCount++;
                } else if ("customer".equals(sender)) {
                    customerCount++;
                    if (m.getContent() != null && !m.getContent().isBlank()) {
                        lastCustomerMsg = m.getContent();
                    }
                }
            }
            StringBuilder sb = new StringBuilder();
            sb.append("客户主要诉求：").append(truncate(lastCustomerMsg, 60)).append("；");
            sb.append("AI 已应答 ").append(aiCount).append(" 轮、客户发 ").append(customerCount)
              .append(" 条，未能解决，已转人工，请人工客服跟进。");
            return sb.toString();
        } catch (Exception e) {
            log.warn("生成转接摘要失败，跳过: sessionId={}", sessionId, e);
            return null;
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    /** 先同技能组查可接待客服，查不到再跨组兜底；返回 null 表示没有可接待的客服。 */
    private Map<String, Object> findAssignableStaff(ChatSession session) {
        Set<Long> rejected = parseRejectedStaffIds(session == null ? null : session.getRejectedStaffIds());
        String skillGroup = session == null ? null : session.getSkillGroup();
        if (StringUtils.hasText(skillGroup)) {
            Map<String, Object> sameGroup = pickAssignableStaff(fetchAvailableStaffList(skillGroup), rejected);
            if (sameGroup != null) {
                return sameGroup;
            }
        }
        return pickAssignableStaff(fetchAvailableStaffList(null), rejected);
    }

    /**
     * 批量拉取可用客服（封装 Feign 调用，失败返回空列表，避免 N+1 调度中单次异常中断整轮）。
     */
    private List<Map<String, Object>> fetchAvailableStaffList(String skillGroup) {
        try {
            Result<List<Map<String, Object>>> result = staffFeignClient.getAvailableStaff(skillGroup);
            if (result != null && result.getCode() == 200 && result.getData() != null) {
                return result.getData();
            }
            log.warn("拉取可用客服返回非成功: skillGroup={}, code={}", skillGroup, result != null ? result.getCode() : "null");
        } catch (Exception e) {
            log.error("拉取可用客服异常: skillGroup={}, error={}", skillGroup, e.getMessage());
        }
        return Collections.emptyList();
    }

    /**
     * 批量版：从循环外预拉取的本地缓存中匹配可接待客服，零 Feign 调用（N+1 优化核心）。
     */
    private Map<String, Object> findAssignableStaff(ChatSession session,
            Map<String, List<Map<String, Object>>> availableBySkill,
            List<Map<String, Object>> availableAll) {
        Set<Long> rejected = parseRejectedStaffIds(session == null ? null : session.getRejectedStaffIds());
        String skillGroup = session == null ? null : session.getSkillGroup();
        if (StringUtils.hasText(skillGroup) && availableBySkill != null) {
            Map<String, Object> sameGroup = pickAssignableStaff(availableBySkill.get(skillGroup), rejected);
            if (sameGroup != null) {
                return sameGroup;
            }
        }
        return pickAssignableStaff(availableAll, rejected);
    }

    /**
     * 从可用客服列表中挑出真正可接待的一位。
     * 客服服务已按「加权分数降序（响应越快、满意度越高越优先）」排序（I2 动态负载均衡），
     * 这里按序取第一个，再剔除已拒绝过本会话的客服，并复核在线状态与接待上限，
     * 杜绝忙碌/离开/离线客服被选中。
     */
    private Map<String, Object> pickAssignableStaff(List<Map<String, Object>> staffList, Set<Long> rejected) {
        if (staffList == null || staffList.isEmpty()) {
            return null;
        }
        for (Map<String, Object> staff : staffList) {
            Long id = parseLongId(staff.get("id"));
            if (id == null || rejected.contains(id)) {
                continue;
            }
            if (!isStaffReceptionReady(staff)) {
                log.debug("跳过不可接待的客服: staffId={}, onlineStatus={}", id, staff.get("onlineStatus"));
                continue;
            }
            return staff;
        }
        return null;
    }

    /** 客服是否处于「已登录且空闲且开启自动接单」：自动分配的唯一候选条件。 */
    private boolean isStaffReceptionReady(Map<String, Object> staff) {
        if (staff == null) {
            return false;
        }
        String onlineStatus = staff.get("onlineStatus") == null ? "" : String.valueOf(staff.get("onlineStatus"));
        if (!CommonConst.ONLINE_STATUS_ONLINE.equals(onlineStatus)) {
            return false;
        }
        // 自动接单开关：缺省（老数据/未返回该字段）视为开启，保证向后兼容；
        // 显式关闭的客服不参与自动分配，只能从队列手动点「接待新客户」。
        Boolean autoAccept = staff.get("autoAccept") == null
                ? Boolean.TRUE
                : Boolean.valueOf(String.valueOf(staff.get("autoAccept")));
        if (!Boolean.TRUE.equals(autoAccept)) {
            return false;
        }
        int current = toInt(staff.get("currentSessionCount"));
        int max = toInt(staff.get("maxSessionCount"));
        return max <= 0 || current < max;
    }

    /**
     * 严格校验目标客服此刻可接待，不满足直接抛异常。
     * 不再做降级放行：客服状态无法确认时宁可让访客排队，也不能让忙碌/离线客服被算作已接入。
     */
    private Map<String, Object> requireReceptionReadyStaff(Long staffId) {
        Result<Map<String, Object>> staffResult;
        try {
            staffResult = staffFeignClient.getStaffById(staffId);
        } catch (Exception e) {
            log.warn("查询客服档案失败，拒绝分配: staffId={}, error={}", staffId, e.getMessage());
            throw new BusinessException("客服服务暂时不可用，无法确认客服是否可接待");
        }
        if (staffResult == null || staffResult.getCode() != 200 || staffResult.getData() == null) {
            throw new BusinessException("客服档案不存在，无法分配");
        }
        Map<String, Object> staff = staffResult.getData();
        String onlineStatus = staff.get("onlineStatus") == null ? "" : String.valueOf(staff.get("onlineStatus"));
        if (!CommonConst.ONLINE_STATUS_ONLINE.equals(onlineStatus)) {
            throw new BusinessException("客服当前为" + onlineStatusLabel(onlineStatus) + "状态，无法接入客户");
        }
        int current = toInt(staff.get("currentSessionCount"));
        int max = toInt(staff.get("maxSessionCount"));
        if (max > 0 && current >= max) {
            throw new BusinessException("客服接待会话数已达上限，无法接入新客户");
        }
        return staff;
    }

    /** 取客服登录账号用于向访客展示；取不到时退化为客服姓名，保证提示文案不缺内容。 */
    private String resolveStaffAccount(Map<String, Object> staff, String fallbackName) {
        Object username = staff == null ? null : staff.get("username");
        if (username != null && !String.valueOf(username).isBlank()) {
            return String.valueOf(username);
        }
        return fallbackName;
    }

    private String onlineStatusLabel(String onlineStatus) {
        if (CommonConst.ONLINE_STATUS_BUSY.equals(onlineStatus)) return "忙碌";
        if (CommonConst.ONLINE_STATUS_AWAY.equals(onlineStatus)) return "离开";
        if (CommonConst.ONLINE_STATUS_OFFLINE.equals(onlineStatus)) return "离线";
        return "非空闲";
    }

    private Set<Long> parseRejectedStaffIds(String raw) {
        Set<Long> ids = new HashSet<>();
        if (raw == null || raw.isBlank()) {
            return ids;
        }
        for (String part : raw.split(",")) {
            Long id = parseLongId(part.trim());
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    private String appendRejectedStaffId(String raw, Long staffId) {
        if (staffId == null) {
            return raw;
        }
        Set<Long> ids = parseRejectedStaffIds(raw);
        ids.add(staffId);
        List<String> parts = new ArrayList<>();
        for (Long id : ids) {
            parts.add(String.valueOf(id));
        }
        return String.join(",", parts);
    }

    private int toInt(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) return ((Number) value).intValue();
        try {
            return Integer.parseInt(value.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 组装转人工结果：排队中给出位次与提示，已接入则给出接入客服账号。
     */
    private Map<String, Object> buildTransferResult(String sessionId, String fallbackMessage) {
        Map<String, Object> result = getQueueStatus(sessionId);
        ChatSession session = getBySessionId(sessionId);
        if (session != null) {
            result.put("staffName", session.getStaffName());
            result.put("staffAccount", session.getStaffAccount());
            result.put("transferSource", session.getTransferSource());
            boolean connected = CommonConst.SESSION_TYPE_HUMAN.equals(session.getType())
                    && CommonConst.SESSION_STATUS_ACTIVE.equals(session.getStatus());
            if (connected) {
                String account = StringUtils.hasText(session.getStaffAccount())
                        ? session.getStaffAccount()
                        : (session.getStaffName() == null ? "-" : session.getStaffName());
                result.put("message", String.format(HUMAN_CONNECTED_TEMPLATE, account));
            } else {
                result.put("message", fallbackMessage != null ? fallbackMessage : NO_STAFF_QUEUE_MESSAGE);
            }
        }
        return result;
    }

    /**
     * 查找该客户可复用的会话：
     * - 复用所有未关闭会话（AI waiting/active、人工 waiting），保证客户刷新页面不丢当前对话上下文；
     * - 唯独不复用 human/active 会话，避免客户刷新后被"强制接入"已分配给其他客服的会话。
     * 客户想继续之前已结束会话需点「重新咨询」，结束后想查看历史请去客服端"历史对话"页。
     */
    private ChatSession findReusableSession(Long customerId) {
        if (customerId == null) {
            return null;
        }
        // 客户自己的所有非 closed 会话均复用（含已被分配的 active human）。
        // 修复 BUG：原先"已分配给其他客服的 active human 不复用"导致客户刷新页面后丢失当前对话，
        // 后端会新建一条 AI 会话，UI 上看不到正在进行的接入状态。
        // forceNew=true（点「重新咨询」）时此处不被调用，由调用方决定新建全新会话。
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatSession::getCustomerId, customerId)
                .ne(ChatSession::getStatus, CommonConst.SESSION_STATUS_CLOSED)
                .orderByDesc(ChatSession::getCreateTime)
                .last("LIMIT 1");
        return this.getOne(wrapper);
    }

    @Override
    public void updateLastMessageTime(String sessionId) {
        LambdaUpdateWrapper<ChatSession> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(ChatSession::getSessionId, sessionId)
                .set(ChatSession::getLastMessageTime, LocalDateTime.now());
        this.update(updateWrapper);
    }

    private Long parseLongId(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.valueOf(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String resolveStaffName(Map<String, Object> staff) {
        Object realName = staff.get("realName");
        if (realName != null && !String.valueOf(realName).isBlank()) {
            return String.valueOf(realName);
        }
        Object username = staff.get("username");
        return username != null ? String.valueOf(username) : null;
    }

    @Override
    public List<ChatSession> getWaitingQueue() {
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();
        // 排队准入强约束：只有真正发生过转人工行为（type=human）的会话才属于人工排队队列。
        // 纯 AI 对话会话创建时状态同样是 waiting，若不过滤 type，
        // 就会出现「客户还在跟 AI 聊天、客服工作台却显示排队客户」的虚假排队。
        wrapper.eq(ChatSession::getStatus, CommonConst.SESSION_STATUS_WAITING)
                .eq(ChatSession::getType, CommonConst.SESSION_TYPE_HUMAN)
                .orderByAsc(ChatSession::getQueuedAt)
                .orderByAsc(ChatSession::getCreateTime)
                .last("LIMIT 200");
        List<ChatSession> queue = this.list(wrapper);
        // I1 智能排队加权 FIFO：按加权分数降序排序（VIP 权重 + 等待时长），同分 FIFO
        return sortQueueByWeight(queue);
    }

    /**
     * I1 智能排队加权 FIFO 排序（创新点）。
     * <p>打分公式：score = waitSeconds × 1.0 + vipLevel × 60
     * <ul>
     *   <li>waitSeconds：会话进入排队到现在已等待的秒数（越早进队分越高）；</li>
     *   <li>vipLevel：客户 VIP 等级 0~3，每升一级等同多等 60 秒（钻石≈多等 3 分钟），优先接入；</li>
     * </ul>
     * 排序：先按 score 降序（高分优先），同分时按进入排队时间升序（先来先服务，保公平）。
     * 客户 VIP 等级经 customerFeignClient 批量拉取；若 Feign 失败降级为纯 FIFO（vipLevel 视为 0），不影响分配。
     */
    private List<ChatSession> sortQueueByWeight(List<ChatSession> queue) {
        if (queue.isEmpty()) {
            return queue;
        }
        // 收集去重客户 ID，批量拉取 VIP 等级（一次 Feign 替代 N 次单查）
        List<Long> customerIds = queue.stream()
                .map(ChatSession::getCustomerId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, Integer> vipMap = new HashMap<>();
        if (!customerIds.isEmpty()) {
            try {
                Result<List<Map<String, Object>>> resp = customerFeignClient.getCustomersByIds(customerIds);
                if (resp != null && resp.getData() != null) {
                    for (Map<String, Object> m : resp.getData()) {
                        Object idObj = m.get("id");
                        Object vipObj = m.get("vipLevel");
                        if (idObj != null && vipObj != null) {
                            vipMap.put(Long.parseLong(String.valueOf(idObj)), Integer.parseInt(String.valueOf(vipObj)));
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("批量拉取客户VIP等级失败，排队打分降级为纯FIFO: {}", e.getMessage());
            }
        }

        LocalDateTime now = LocalDateTime.now();
        List<ChatSession> sorted = new ArrayList<>(queue);
        sorted.sort((a, b) -> {
            double sa = computeQueueScore(a, vipMap, now);
            double sb = computeQueueScore(b, vipMap, now);
            if (Math.abs(sa - sb) > 1e-9) {
                return Double.compare(sb, sa); // 降序：高分优先
            }
            // 同分按进入排队时间升序（先来先服务）
            LocalDateTime qa = a.getQueuedAt() != null ? a.getQueuedAt() : a.getCreateTime();
            LocalDateTime qb = b.getQueuedAt() != null ? b.getQueuedAt() : b.getCreateTime();
            if (qa == null && qb == null) return 0;
            if (qa == null) return 1;
            if (qb == null) return -1;
            return qa.compareTo(qb);
        });
        return sorted;
    }

    /** I1 排队打分：waitSeconds × 1.0 + vipLevel × 60（纯函数，无实例状态依赖，可独立单测） */
    static double computeQueueScore(ChatSession s, Map<Long, Integer> vipMap, LocalDateTime now) {
        long waitSeconds = 0;
        LocalDateTime q = s.getQueuedAt() != null ? s.getQueuedAt() : s.getCreateTime();
        if (q != null) {
            long secs = Duration.between(q, now).getSeconds();
            waitSeconds = Math.max(0, secs);
        }
        int vip = vipMap.getOrDefault(s.getCustomerId(), 0);
        if (vip < 0) vip = 0;
        if (vip > 3) vip = 3;
        return waitSeconds * 1.0 + vip * 60.0;
    }

    /**
     * 排队会话调度（每 15 秒扫描一次等待队列）：
     * 受「客服接入模式」总开关（chat.reception_mode）控制：
     * <ul>
     *   <li>manual（手动接入，默认）：所有转人工来源的会话都保持排队，等客服在工作台点「接待新客户」，后台不代劳；</li>
     *   <li>auto（自动接入）：系统把排队会话自动分配给空闲客服——
     *       AI 转人工且开启确认开关时先向客服发确认请求、客服确认后才接入；其余（AI 关确认 / 手动转人工）直接分配。</li>
     * </ul>
     * 同时清理「访客排队期间已关掉对话窗口」的僵尸排队记录。
     */
    @Override
    @Scheduled(fixedDelay = 15000)
    public void dispatchWaitingQueue() {
        List<ChatSession> queue = getWaitingQueue();
        if (queue.isEmpty()) {
            return;
        }

        // N+1 优化：循环外按队列出现的不同技能组各批量拉取一次可用客服 + 一次全量兜底，
        // 循环内仅做内存匹配，避免每个会话重复发起 Feign 调用（原最坏 2N 次）。
        Set<String> queueSkillGroups = queue.stream()
                .map(ChatSession::getSkillGroup)
                .filter(sg -> StringUtils.hasText(sg))
                .collect(Collectors.toSet());
        Map<String, List<Map<String, Object>>> availableBySkill = new HashMap<>();
        for (String sg : queueSkillGroups) {
            availableBySkill.put(sg, fetchAvailableStaffList(sg));
        }
        List<Map<String, Object>> availableAll = fetchAvailableStaffList(null);

        boolean needConfirm = transferConfigService.isAiTransferNeedConfirm();
        boolean autoReception = transferConfigService.isAutoReception();
        // 本轮已占用（分配或已发出确认请求）的客服，避免同一客服在同一轮被塞多个会话
        Set<Long> occupiedStaffIds = new HashSet<>();

        for (ChatSession session : queue) {
            // 边界场景：访客排队期间关闭了对话窗口 → 清理排队记录，
            // 避免客服工作台长期挂着永远等不到的排队客户
            if (chatWebSocketHandler.isVisitorLeft(session.getSessionId(), VISITOR_LEAVE_GRACE_MILLIS)) {
                cancelQueue(session.getSessionId());
                continue;
            }

            // 接入模式总开关：manual-所有转人工来源都等客服主动接待；auto-进入自动分配流程
            if (!autoReception) {
                continue;
            }

            // auto 模式：AI 转人工且开启确认开关 → 先发确认请求给目标客服
            if (needConfirm && CommonConst.TRANSFER_SOURCE_AI.equals(session.getTransferSource())) {
                // 已在等待某客服确认的会话不重复推送，等客服处理
                if (session.getPendingStaffId() != null) {
                    continue;
                }
                Map<String, Object> candidate = findAssignableStaff(session, availableBySkill, availableAll);
                if (candidate == null) {
                    break;
                }
                Long staffId = parseLongId(candidate.get("id"));
                if (staffId == null || occupiedStaffIds.contains(staffId)) {
                    continue;
                }
                markPendingConfirm(session.getSessionId(), staffId);
                chatWebSocketHandler.broadcastAiTransferConfirm(session, staffId);
                occupiedStaffIds.add(staffId);
                log.info("排队会话发起AI转人工确认: sessionId={}, staffId={}", session.getSessionId(), staffId);
                continue;
            }

            // auto 模式其余情况（AI 转人工关确认 / 手动转人工）：有空闲客服就直接分配
            Map<String, Object> candidate = findAssignableStaff(session, availableBySkill, availableAll);
            if (candidate == null) {
                break;
            }
            Long staffId = parseLongId(candidate.get("id"));
            if (staffId == null || occupiedStaffIds.contains(staffId)) {
                continue;
            }
            try {
                assignStaff(session.getSessionId(), staffId, resolveStaffName(candidate));
                occupiedStaffIds.add(staffId);
                log.info("排队会话自动分配客服: sessionId={}, staffId={}", session.getSessionId(), staffId);
            } catch (BusinessException e) {
                log.warn("排队会话自动分配失败: sessionId={}, reason={}", session.getSessionId(), e.getMessage());
            }
        }
    }

    @Override
    public Map<String, Object> getQueueStatus(String sessionId) {
        ChatSession session = getBySessionId(sessionId);
        if (session == null) {
            throw new BusinessException("会话不存在");
        }

        List<ChatSession> queue = getWaitingQueue();
        int position = 0;
        for (int i = 0; i < queue.size(); i++) {
            if (sessionId.equals(queue.get(i).getSessionId())) {
                position = i + 1;
                break;
            }
        }

        boolean waitingForStaff = CommonConst.SESSION_TYPE_HUMAN.equals(session.getType())
                && CommonConst.SESSION_STATUS_WAITING.equals(session.getStatus());
        Map<String, Object> result = new HashMap<>();
        result.put("waitingForStaff", waitingForStaff);
        result.put("queuePosition", position > 0 ? position : null);
        result.put("aheadCount", position > 0 ? position - 1 : 0);
        result.put("queueSize", queue.size());
        result.put("status", session.getStatus());
        result.put("type", session.getType());
        result.put("transferSource", session.getTransferSource());
        result.put("staffName", session.getStaffName());
        result.put("staffAccount", session.getStaffAccount());
        result.put("connected", CommonConst.SESSION_TYPE_HUMAN.equals(session.getType())
                && CommonConst.SESSION_STATUS_ACTIVE.equals(session.getStatus()));
        result.put("updatedAt", System.currentTimeMillis());
        return result;
    }

    @Override
    public ChatSession getBySessionId(String sessionId) {
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatSession::getSessionId, sessionId);
        return this.getOne(wrapper);
    }

    @Override
    public List<ChatSession> getSessionsByCustomerId(Long customerId) {
        // 修诊断报告 5：默认返回最近 50 条，避免单客户会话过多时一次性加载全表
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatSession::getCustomerId, customerId)
                .orderByDesc(ChatSession::getCreateTime)
                .last("LIMIT 50");
        List<ChatSession> list = this.list(wrapper);
        // 客户口径：统计客服发来的未读消息
        fillUnread(list, CommonConst.SENDER_TYPE_CUSTOMER);
        return list;
    }

    @Override
    public List<ChatSession> getSessionsByStaffId(Long staffId) {
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatSession::getStaffId, staffId)
                .orderByDesc(ChatSession::getCreateTime)
                .last("LIMIT 50");
        List<ChatSession> list = this.list(wrapper);
        // 客服口径：统计客户发来的未读消息
        fillUnread(list, CommonConst.SENDER_TYPE_STAFF);
        return list;
    }

    /**
     * 为会话列表批量填充「当前阅读者视角的未读消息数」。
     *
     * <p>必须一次 IN 查询统计全部会话，不能逐会话查询：客服工作台以 500ms 间隔轮询会话列表，
     * 逐条查询会把 N 次 SQL 放大成每秒数百次查询。
     *
     * <p>无未读的会话显式填 0（而非留 null），让前端可以安全地直接渲染角标。
     */
    private void fillUnread(List<ChatSession> sessions, String readerRole) {
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        List<String> sessionIds = sessions.stream()
                .map(ChatSession::getSessionId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (sessionIds.isEmpty()) {
            return;
        }
        Map<String, Long> unreadMap = chatMessageService.countUnreadBySessions(sessionIds, readerRole);
        for (ChatSession session : sessions) {
            Long count = unreadMap.get(session.getSessionId());
            session.setUnread(count == null ? 0 : count.intValue());
        }
    }

    @Override
    public Map<String, Object> listSessions(long current, long size, String status, String type, String channel, String keyword, Long customerId, Long staffId, String readerRole) {
        Page<ChatSession> page = new Page<>(current, size);
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();

        if (customerId != null) {
            wrapper.eq(ChatSession::getCustomerId, customerId);
        }
        // staffId 用于客服工作台仅展示自己会话；等待队列（WAITING）不应用此过滤，保持全量可见
        if (staffId != null && !CommonConst.SESSION_STATUS_WAITING.equals(status)) {
            wrapper.eq(ChatSession::getStaffId, staffId);
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(ChatSession::getStatus, status);
        }
        if (StringUtils.hasText(type)) {
            wrapper.eq(ChatSession::getType, type);
        }
        if (StringUtils.hasText(channel)) {
            wrapper.eq(ChatSession::getChannel, channel);
        }
        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(ChatSession::getSessionId, keyword)
                    .or().like(ChatSession::getCustomerName, keyword)
                    .or().like(ChatSession::getStaffName, keyword));
        }

        wrapper.orderByDesc(ChatSession::getCreateTime);
        Page<ChatSession> result = this.page(page, wrapper);

        // 会话列表角标：按调用者角色统计未读（客户看客服消息、客服看客户消息），一次批量查询
        fillUnread(result.getRecords(), readerRole);

        Map<String, Object> map = new HashMap<>();
        map.put("current", result.getCurrent());
        map.put("size", result.getSize());
        map.put("total", result.getTotal());
        map.put("pages", result.getPages());
        map.put("records", result.getRecords());
        return map;
    }

    @Override
    public long getActiveSessionCount() {
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatSession::getStatus, CommonConst.SESSION_STATUS_ACTIVE);
        return this.count(wrapper);
    }

    @Override
    public Map<String, Long> getSessionTrend(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime end = endDate.plusDays(1).atStartOfDay();
        List<Map<String, Object>> rows = baseMapper.selectSessionTrend(start, end);
        Map<String, Long> trend = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String day = String.valueOf(row.get("day"));
            Long cnt = ((Number) row.get("cnt")).longValue();
            trend.put(day, cnt);
        }
        return trend;
    }

    private void reserveStaffSlot(Long staffId) {
        if (staffId == null) return;
        staffCountSyncService.incrementWithRetry(staffId);
    }

    private void releaseStaffSlot(Long staffId) {
        if (staffId == null) return;
        staffCountSyncService.decrementWithRetry(staffId);
    }
}
