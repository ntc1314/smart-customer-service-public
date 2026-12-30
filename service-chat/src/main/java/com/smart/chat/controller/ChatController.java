package com.smart.chat.controller;

import com.smart.chat.entity.ChatMessage;
import com.smart.chat.entity.ChatSession;
import com.smart.chat.websocket.ChatWebSocketHandler;
import com.smart.chat.service.ChatMessageService;
import com.smart.chat.service.ChatSessionService;
import com.smart.common.constant.CommonConst;
import com.smart.common.exception.BusinessException;
import com.smart.common.vo.Result;
import com.alibaba.fastjson2.JSON;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 聊天控制器
 */
@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
@Slf4j
public class ChatController {

    private final ChatSessionService chatSessionService;
    private final ChatMessageService chatMessageService;
    private final ChatWebSocketHandler chatWebSocketHandler;
    private final com.smart.chat.feign.StaffFeignClient staffFeignClient;

    /** 图片上传根目录（容器内建议挂载为持久化卷），默认服务进程工作目录下的 uploads */
    @Value("${chat.upload.dir:./uploads}")
    private String uploadDir;

    /** 允许上传的图片类型（扩展名） */
    private static final Set<String> ALLOWED_IMAGE_EXT = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp");
    /** 单张图片最大 5MB */
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;

    /**
     * Day 14 I8 情绪告警广播入口。
     *
     * <p>AI 侧 EmotionAnalysisService 经 Feign 调用本端点，把告警 JSON 实时转发给所有在线客服/管理员 WS。
     * 本端点仅做转发，不写任何业务状态；告警体由 AI 侧构造（含 type=EMOTION_ALERT、sessionId、label、score 等）。
     */
    @PostMapping("/staff/alert")
    public Result<Void> pushStaffAlert(@RequestBody String payload) {
        if (payload == null || payload.isBlank()) {
            return Result.error("告警内容为空");
        }
        chatWebSocketHandler.broadcastToStaff(payload);
        log.info("I8 情绪告警已转发给在线客服");
        return Result.success();
    }

    // ========== 权限校验辅助方法 ==========

    private Long parseUserId(String userId) {
        if (userId == null || userId.isEmpty()) {
            throw new BusinessException(403, "无权访问：缺少身份信息");
        }
        try {
            return Long.valueOf(userId);
        } catch (NumberFormatException e) {
            throw new BusinessException(403, "无权访问：身份信息无效");
        }
    }

    private void checkCustomerAccess(Long ownerCustomerId, String userId, String role) {
        if (!"customer".equals(role)) {
            return;
        }
        Long uid = parseUserId(userId);
        if (ownerCustomerId == null || !uid.equals(ownerCustomerId)) {
            throw new BusinessException(403, "无权访问该资源");
        }
    }

    private void checkNotCustomer(String userId, String role) {
        if ("customer".equalsIgnoreCase(role)) {
            throw new BusinessException(403, "无权执行此操作");
        }
    }

    private void checkSessionOwnership(String sessionId, String userId, String role) {
        if (!"customer".equals(role)) {
            return;
        }
        ChatSession session = chatSessionService.getBySessionId(sessionId);
        checkCustomerAccess(session != null ? session.getCustomerId() : null, userId, role);
    }

    // ========== 会话读操作 ==========

    /**
     * 获取会话详情
     */
    @GetMapping("/session/{sessionId}")
    public Result<ChatSession> getSession(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        ChatSession session = chatSessionService.getBySessionId(sessionId);
        checkCustomerAccess(session != null ? session.getCustomerId() : null, userId, role);
        return Result.success(session);
    }

    /**
     * 获取会话列表（分页）
     */
    @GetMapping("/session")
    public Result<Map<String, Object>> listSessions(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long staffId) {
        Long customerIdFilter = "customer".equals(role) ? parseUserId(userId) : null;
        return Result.success(chatSessionService.listSessions(current, size, status, type, channel, keyword, customerIdFilter, staffId, role));
    }

    /**
     * 获取客户的会话列表
     */
    @GetMapping("/session/customer/{customerId}")
    public Result<List<ChatSession>> getSessionsByCustomerId(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long customerId) {
        if ("customer".equals(role)) {
            // 客户只能查询自己的会话，强制使用 token 中的用户 ID，避免脏 ID 误判与越权
            customerId = parseUserId(userId);
        }
        return Result.success(chatSessionService.getSessionsByCustomerId(customerId));
    }

    /**
     * 获取客服的会话列表（仅 admin/staff）
     */
    @GetMapping("/session/staff/{staffId}")
    public Result<List<ChatSession>> getSessionsByStaffId(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long staffId) {
        checkNotCustomer(userId, role);
        return Result.success(chatSessionService.getSessionsByStaffId(staffId));
    }

    /**
     * 获取等待队列（仅 admin/staff）
     */
    @GetMapping("/session/waiting-queue")
    public Result<List<ChatSession>> getWaitingQueue(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        checkNotCustomer(userId, role);
        return Result.success(chatSessionService.getWaitingQueue());
    }

    /**
     * 获取客户当前会话的人工排队状态
     */
    @GetMapping("/session/{sessionId}/queue-status")
    public Result<Map<String, Object>> getQueueStatus(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        checkSessionOwnership(sessionId, userId, role);
        return Result.success(chatSessionService.getQueueStatus(sessionId));
    }

    /**
     * 获取活跃会话数（仅 admin/staff）
     */
    @GetMapping("/session/active/count")
    public Result<Long> getActiveSessionCount(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        checkNotCustomer(userId, role);
        return Result.success(chatSessionService.getActiveSessionCount());
    }

    /**
     * 获取会话统计（仅 admin/staff），用于仪表盘趋势与今日接待量
     */
    @GetMapping("/session/stats")
    public Result<Map<String, Object>> getSessionStats(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        checkNotCustomer(userId, role);
        LocalDate today = LocalDate.now();
        if (startDate == null || endDate == null) {
            endDate = today;
            startDate = today.minusDays(6);
        }
        // P2·统计趋势时间范围校验（≤90 天）：避免前端拉取超长区间触发全表扫描拖垮 DB
        LocalDate upper = endDate.isAfter(today) ? today : endDate;
        LocalDate lower = startDate.isBefore(upper.minusDays(90)) ? upper.minusDays(90) : startDate;
        startDate = lower;
        endDate = upper;
        Map<String, Long> trend = chatSessionService.getSessionTrend(startDate, endDate);
        Map<String, Object> data = new HashMap<>();
        data.put("todaySessions", trend.getOrDefault(today.toString(), 0L));
        data.put("trend", trend);
        return Result.success(data);
    }

    // ========== 会话写操作 ==========

    /**
     * 创建会话
     */
    @PostMapping("/session")
    public Result<ChatSession> createSession(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody CreateSessionRequest request) {
        if ("customer".equals(role)) {
            Long uid = parseUserId(userId);
            request.setCustomerId(uid);
        }
        ChatSession session = chatSessionService.createSession(
                request.getCustomerId(), request.getCustomerName(), request.getChannel(), request.getSkillGroup(),
                Boolean.TRUE.equals(request.getForceNew()));
        return Result.success("创建会话成功", session);
    }

    /**
     * 关闭会话
     */
    @PutMapping("/session/{sessionId}/close")
    public Result<Void> closeSession(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        checkSessionOwnership(sessionId, userId, role);
        chatSessionService.closeSession(sessionId);
        chatWebSocketHandler.broadcastSessionUpdated(sessionId, "closed");
        return Result.success("会话已关闭", null);
    }

    /** 删除历史会话及其消息（仅管理员/客服）。 */
    @DeleteMapping("/session/{sessionId}")
    public Result<Void> deleteSession(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        checkNotCustomer(userId, role);
        chatSessionService.deleteSession(sessionId);
        return Result.success("历史会话已删除", null);
    }

    /**
     * 分配客服（仅 admin/staff）
     */
    @PutMapping("/session/{sessionId}/assign")
    public Result<Void> assignStaff(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId, @RequestBody AssignStaffRequest request) {
        checkNotCustomer(userId, role);
        chatSessionService.assignStaff(sessionId, request.getStaffId(), request.getStaffName());
        chatWebSocketHandler.broadcastSessionUpdated(sessionId, "assigned");
        return Result.success("客服分配成功", null);
    }

    /**
     * 客服主动接管会话（仅 admin/staff）
     */
    @PutMapping("/session/{sessionId}/accept")
    public Result<Void> acceptSession(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId, @RequestBody AssignStaffRequest request) {
        checkNotCustomer(userId, role);
        chatSessionService.acceptSession(sessionId, request.getStaffId(), request.getStaffName());
        chatWebSocketHandler.broadcastSessionUpdated(sessionId, "accepted");
        return Result.success("会话接管成功", null);
    }

    /**
     * 会话转人工。
     *
     * @param source 转人工来源：manual-访客手动点击（默认），ai-AI 自动判定。
     *               两种来源后续交互不同：手动一律排队等客服接待；AI 由系统开关决定是否要先经客服确认。
     */
    @PutMapping("/session/{sessionId}/transfer-human")
    public Result<Map<String, Object>> transferToHuman(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId,
            @RequestParam(value = "source", required = false) String source) {
        checkSessionOwnership(sessionId, userId, role);
        Map<String, Object> result = chatSessionService.transferToHuman(sessionId, source);
        boolean connected = Boolean.TRUE.equals(result.get("connected"));
        chatWebSocketHandler.broadcastSessionUpdated(sessionId, connected ? "assigned" : "transfer");
        // 转人工后主动推送给在线客服，避免客服端依赖轮询才能看到排队客户
        chatWebSocketHandler.broadcastNewSession(chatSessionService.getBySessionId(sessionId));
        return Result.success(connected ? "已接入人工客服" : "已进入人工排队", result);
    }

    /**
     * 客服处理 AI 自动转人工的确认请求（仅 admin/staff）。
     * 确认接入后会话接通；拒绝移交则访客继续排队，等待其他空闲客服。
     */
    @PostMapping("/session/{sessionId}/ai-transfer/confirm")
    public Result<Map<String, Object>> confirmAiTransfer(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId,
            @RequestBody AiTransferConfirmRequest request) {
        checkNotCustomer(userId, role);
        boolean accepted = Boolean.TRUE.equals(request.getAccepted());
        Map<String, Object> result = chatSessionService.confirmAiTransfer(
                sessionId, request.getStaffId(), request.getStaffName(), accepted);
        chatWebSocketHandler.broadcastSessionUpdated(sessionId, accepted ? "assigned" : "transfer");
        return Result.success(accepted ? "已确认接入" : "已拒绝移交，访客继续排队", result);
    }

    /**
     * 取消排队：访客关闭对话窗口/放弃排队时调用，同步清理客服工作台的排队记录。
     */
    @PostMapping("/session/{sessionId}/queue/cancel")
    public Result<Void> cancelQueue(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        checkSessionOwnership(sessionId, userId, role);
        chatSessionService.cancelQueue(sessionId);
        chatWebSocketHandler.broadcastSessionUpdated(sessionId, "queue_cancelled");
        return Result.success("已退出排队", null);
    }

    // ========== 消息操作 ==========

    /**
     * 获取历史消息
     */
    @GetMapping("/message/{sessionId}")
    public Result<List<ChatMessage>> getHistoryMessages(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        checkSessionOwnership(sessionId, userId, role);
        List<ChatMessage> messages = chatMessageService.getHistoryMessages(sessionId);
        // 内部备注仅对客服/管理员可见，客户视图必须过滤（协同备注不泄露给客户）
        if ("customer".equalsIgnoreCase(role)) {
            messages = messages.stream()
                    .filter(m -> !"internal".equalsIgnoreCase(m.getContentType()))
                    .toList();
        }
        return Result.success(messages);
    }

    /**
     * 获取最近N条消息
     */
    @GetMapping("/message/{sessionId}/recent")
    public Result<List<ChatMessage>> getRecentMessages(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId,
            @RequestParam(defaultValue = "20") int limit) {
        checkSessionOwnership(sessionId, userId, role);
        return Result.success(chatMessageService.getRecentMessages(sessionId, limit));
    }

    /**
     * 发送消息（REST接口，用于非WebSocket场景或WS降级）
     */
    @PostMapping("/message")
    public Result<ChatMessage> sendMessage(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestBody ChatMessage message) {
        checkSessionOwnership(message.getSessionId(), userId, role);
        ChatMessage saved = chatMessageService.sendMessage(message);
        // 客户消息刷新会话最后消息时间，供 active 空闲超时判断
        if (CommonConst.SENDER_TYPE_CUSTOMER.equals(saved.getSenderType())) {
            chatSessionService.updateLastMessageTime(saved.getSessionId());
        }
        // 客服首条回复等待中的会话时自动接管（与 WebSocket 路径保持一致）
        if (CommonConst.SENDER_TYPE_STAFF.equals(saved.getSenderType())) {
            ChatSession session = chatSessionService.getBySessionId(saved.getSessionId());
            if (session != null && CommonConst.SESSION_STATUS_WAITING.equals(session.getStatus())) {
                chatSessionService.acceptSession(saved.getSessionId(), saved.getSenderId(), username);
                chatWebSocketHandler.broadcastSessionUpdated(saved.getSessionId(), "accepted");
            }
        }
        // REST 降级场景必须广播，否则对端收不到消息
        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("type", "CHAT");
        payload.put("eventType", "chat");
        payload.put("sessionId", saved.getSessionId());
        payload.put("id", saved.getId() == null ? null : String.valueOf(saved.getId()));
        payload.put("senderType", saved.getSenderType());
        payload.put("senderId", saved.getSenderId() == null ? null : String.valueOf(saved.getSenderId()));
        payload.put("content", saved.getContent());
        payload.put("contentType", saved.getContentType());
        payload.put("mediaUrl", saved.getMediaUrl());
        // 新消息的已读状态（AI 已读=1，其余=0）：前端据此决定气泡是否显示「已读」
        payload.put("readStatus", saved.getReadStatus());
        payload.put("timestamp", saved.getCreateTime() == null ? System.currentTimeMillis() : saved.getCreateTime().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        chatWebSocketHandler.broadcastToSession(message.getSessionId(), JSON.toJSONString(payload));
        return Result.success(saved);
    }

    /**
     * 发送内部备注（协同）：仅客服/管理员可见，不进入客户会话视图。
     * <p>实现要点：消息以 {@code contentType=internal} 落库，且只向客服侧广播
     * （{@code broadcastToStaff}），客户的长连接不会收到，历史消息接口也会对客户角色过滤。
     */
    @PostMapping("/message/internal")
    public Result<ChatMessage> sendInternalNote(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestBody ChatMessage message) {
        if (!"admin".equalsIgnoreCase(role) && !"staff".equalsIgnoreCase(role)) {
            throw new BusinessException(403, "仅客服或管理员可发送内部备注");
        }
        if (message.getSessionId() == null || message.getContent() == null || message.getContent().isBlank()) {
            throw new BusinessException(400, "会话ID与备注内容不能为空");
        }
        checkSessionOwnership(message.getSessionId(), userId, role);

        ChatMessage note = new ChatMessage();
        note.setSessionId(message.getSessionId());
        note.setSenderType(CommonConst.SENDER_TYPE_STAFF);
        // 优先使用前端传入的客服档案ID，缺失时退回 token 中的用户ID
        note.setSenderId(message.getSenderId() != null
                ? message.getSenderId()
                : (userId == null ? null : Long.valueOf(userId)));
        note.setContent(message.getContent());
        note.setContentType("internal");
        ChatMessage saved = chatMessageService.sendMessage(note);

        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("type", "CHAT");
        payload.put("eventType", "chat");
        payload.put("sessionId", saved.getSessionId());
        payload.put("id", saved.getId() == null ? null : String.valueOf(saved.getId()));
        payload.put("senderType", saved.getSenderType());
        payload.put("senderId", saved.getSenderId() == null ? null : String.valueOf(saved.getSenderId()));
        payload.put("content", saved.getContent());
        payload.put("contentType", "internal");
        payload.put("internal", true);
        payload.put("timestamp", saved.getCreateTime() == null ? System.currentTimeMillis()
                : saved.getCreateTime().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        // 仅客服侧可见：内部备注不回推给客户
        chatWebSocketHandler.broadcastToStaff(JSON.toJSONString(payload));
        return Result.success(saved);
    }

    // ========== 已读回执 / 未读计数 ==========

    /**
     * 标记会话内「对我而言的对方消息」为已读。
     *
     * <p>阅读者身份取自网关注入的 X-User-Role（客户/客服/管理员），不接受前端自报角色，
     * 否则客户可以把客服刚发的消息标成已读、伪造回执。会话归属由 checkSessionOwnership 校验。
     *
     * <p>幂等：重复调用第二次影响行数为 0。只有真的把未读变成已读（affected &gt; 0）才广播回执，
     * 避免前端（打开会话 + 收到消息 + 可见性变化）重复触发产生回执风暴。
     *
     * @return unread 固定 0（调用后该阅读者已无未读）；affected 为本次实际标记条数
     */
    @PostMapping("/message/{sessionId}/read")
    public Result<Map<String, Object>> markSessionRead(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        checkSessionOwnership(sessionId, userId, role);
        int affected = chatMessageService.markReadBySession(sessionId, role);
        if (affected > 0) {
            // 通知该会话的其它订阅者（尤其是消息发送方）把气泡刷新为「已读」
            chatWebSocketHandler.broadcastMessageRead(sessionId, role);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("unread", 0);
        data.put("affected", affected);
        return Result.success(data);
    }

    /**
     * 查询会话对当前阅读者的未读消息数（未读角标兜底 / 前端自检用）。
     */
    @GetMapping("/message/{sessionId}/unread-count")
    public Result<Map<String, Object>> getUnreadCount(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String sessionId) {
        checkSessionOwnership(sessionId, userId, role);
        Map<String, Object> data = new HashMap<>();
        data.put("unread", chatMessageService.countUnread(sessionId, role));
        return Result.success(data);
    }

    // ========== 图片上传 / 访问 ==========

    /**
     * 聊天图片上传。
     *
     * <p>仅做图片类型与大小校验（≤5MB，扩展名白名单），不依赖业务会话参数，
     * 由网关从 JWT 注入的 X-User-Id/X-User-Role 做鉴权（客户/客服均可上传）。
     * 上传成功后返回可直接访问的图片 URL，前端再以「图片消息」形式经 WebSocket/REST 发出。</p>
     */
    @PostMapping("/upload")
    public Result<Map<String, Object>> uploadImage(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam("file") MultipartFile file) {
        if (userId == null || userId.isBlank()) {
            throw new BusinessException(403, "无权访问：缺少身份信息");
        }
        if (file == null || file.isEmpty()) {
            return Result.error(400, "请选择要上传的图片");
        }
        if (file.getSize() > MAX_IMAGE_SIZE) {
            return Result.error(400, "图片过大，请上传不超过 5MB 的图片");
        }
        // P2 收尾：魔数（文件头）校验，防止伪造扩展名/ content-type 绕过真实类型检测
        if (!isImageByMagicNumber(file)) {
            return Result.error(400, "文件内容不是图片（魔数校验失败）");
        }
        String originalName = StringUtils.cleanPath(file.getOriginalFilename() != null ? file.getOriginalFilename() : "");
        String ext = "";
        int dot = originalName.lastIndexOf('.');
        if (dot > 0) {
            ext = originalName.substring(dot + 1).toLowerCase();
        }
        if (!ALLOWED_IMAGE_EXT.contains(ext)) {
            return Result.error(400, "仅支持 jpg/png/gif/webp/bmp 格式的图片");
        }
        // content-type 双重校验，避免仅靠扩展名绕过
        String contentType = file.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("image/")) {
            return Result.error(400, "文件内容不是图片");
        }

        try {
            Path dir = Paths.get(uploadDir);
            Files.createDirectories(dir);
            String storedName = UUID.randomUUID() + "." + ext;
            Path target = dir.resolve(storedName).normalize();
            // 防止路径穿越：解析后必须仍在上传目录内
            if (!target.startsWith(dir.toAbsolutePath().normalize())) {
                return Result.error(400, "非法文件名");
            }
            Files.copy(file.getInputStream(), target);

            String url = "/api/chat/uploads/" + storedName;
            Map<String, Object> data = new HashMap<>();
            data.put("url", url);
            data.put("contentType", CommonConst.CONTENT_TYPE_IMAGE);
            return Result.success("上传成功", data);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("图片上传失败: {}", e.getMessage(), e);
            return Result.error("图片上传失败，请稍后再试");
        }
    }

    /**
     * 魔数（文件头）校验：读取文件前若干字节，比对常见图片格式签名，
     * 防止攻击者伪造扩展名 / content-type 上传非图片文件（如 webshell）。
     */
    private boolean isImageByMagicNumber(MultipartFile file) {
        try (java.io.InputStream in = file.getInputStream()) {
            byte[] head = new byte[12];
            int read = in.read(head);
            if (read < 4) return false;
            // JPEG: FF D8 FF
            if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) return true;
            // PNG: 89 50 4E 47 0D 0A 1A 0A
            if (read >= 8 && head[0] == (byte) 0x89 && head[1] == 0x50 && head[2] == 0x4E && head[3] == 0x47
                    && head[4] == 0x0D && head[5] == 0x0A && head[6] == 0x1A && head[7] == 0x0A) return true;
            // GIF: 47 49 46 38 (GIF8)
            if (read >= 4 && head[0] == 0x47 && head[1] == 0x49 && head[2] == 0x46 && head[3] == 0x38) return true;
            // BMP: 42 4D (BM)
            if (read >= 2 && head[0] == 0x42 && head[1] == 0x4D) return true;
            // WEBP: 52 49 46 46 (RIFF) .... 57 45 42 50 (WEBP)
            if (read >= 12 && head[0] == 0x52 && head[1] == 0x49 && head[2] == 0x46 && head[3] == 0x46
                    && head[8] == 0x57 && head[9] == 0x45 && head[10] == 0x42 && head[11] == 0x50) return true;
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 访问已上传的聊天图片。返回原始二进制流，浏览器 <img> 直接引用。
     * 文件名已为服务端生成的 UUID，仍做规范化与目录边界校验，杜绝路径穿越。
     */
    @GetMapping("/uploads/{filename}")
    public ResponseEntity<Resource> getImage(@PathVariable String filename) {
        String clean = StringUtils.cleanPath(filename);
        if (clean.contains("..") || clean.contains("/") || clean.contains("\\")) {
            return ResponseEntity.badRequest().build();
        }
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Path target = dir.resolve(clean).normalize();
            if (!target.startsWith(dir) || !Files.exists(target) || Files.isDirectory(target)) {
                return ResponseEntity.notFound().build();
            }
            Resource resource = new UrlResource(target.toUri());
            String contentType = Files.probeContentType(target);
            if (contentType == null) {
                contentType = "application/octet-stream";
            }
            String encodedName = URLEncoder.encode(clean, StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + encodedName + "\"")
                    .header(HttpHeaders.CACHE_CONTROL, "public, max-age=86400")
                    .body(resource);
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * 撤回自己发送的消息。原文保留在数据库中用于审计，客户端只看到撤回状态。
     */
    @PutMapping("/message/{id}/recall")
    public Result<ChatMessage> recallMessage(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id) {
        ChatMessage message = chatMessageService.getById(id);
        if (message == null) {
            throw new BusinessException("消息不存在");
        }
        checkSessionOwnership(message.getSessionId(), userId, role);
        checkRecallPermission(message, userId, role);

        ChatMessage recalled = chatMessageService.recallMessage(id);
        Map<String, Object> event = new java.util.HashMap<>();
        event.put("type", "MESSAGE_RECALLED");
        event.put("eventType", "message_recalled");
        event.put("sessionId", recalled.getSessionId());
        event.put("id", String.valueOf(recalled.getId()));
        event.put("senderType", recalled.getSenderType());
        event.put("content", recalled.getContent());
        event.put("recalled", true);
        event.put("recalledAt", recalled.getRecalledAt() == null ? null : recalled.getRecalledAt().toString());
        chatWebSocketHandler.broadcastToSession(recalled.getSessionId(), JSON.toJSONString(event));
        return Result.success("消息已撤回", recalled);
    }

    /**
     * 物理删除消息，仅供后台管理员/客服清理使用；客户侧应使用撤回。
     */
    @DeleteMapping("/message/{id}")
    public Result<Void> deleteMessage(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable Long id) {
        checkNotCustomer(userId, role);
        ChatMessage message = chatMessageService.getById(id);
        if (message == null) {
            throw new BusinessException("消息不存在");
        }
        checkSessionOwnership(message.getSessionId(), userId, role);
        chatMessageService.removeById(id);
        return Result.success("删除消息成功", null);
    }

    private void checkRecallPermission(ChatMessage message, String userId, String role) {
        String senderType = message.getSenderType();
        if (!"customer".equalsIgnoreCase(senderType) && !"staff".equalsIgnoreCase(senderType)) {
            throw new BusinessException(403, "AI消息不能撤回");
        }
        if ("admin".equalsIgnoreCase(role)) {
            return;
        }

        Long uid = parseUserId(userId);
        boolean customerOwnMessage = "customer".equalsIgnoreCase(role)
                && "customer".equalsIgnoreCase(senderType)
                && uid.equals(message.getSenderId());
        boolean staffOwnMessage = "staff".equalsIgnoreCase(role)
                && "staff".equalsIgnoreCase(senderType)
                && uid.equals(message.getSenderId());
        if (!customerOwnMessage && !staffOwnMessage) {
            throw new BusinessException(403, "只能撤回自己发送的消息");
        }
    }

    // ========== 内部请求类 ==========

    @Data
    public static class CreateSessionRequest {
        private Long customerId;
        private String customerName;
        private String channel;
        private String skillGroup;
        private Boolean forceNew;
    }

    @Data
    public static class AssignStaffRequest {
        private Long staffId;
        private String staffName;
    }

    @Data
    public static class AiTransferConfirmRequest {
        private Long staffId;
        private String staffName;
        /** true-确认接入；false-拒绝移交 */
        private Boolean accepted;
    }
}
