package com.smart.common.constant;

/**
 * 公共常量类
 */
public final class CommonConst {

    private CommonConst() {
    }

    // ========== HTTP Header ==========
    /**
     * Authorization 请求头
     */
    public static final String AUTHORIZATION_HEADER = "Authorization";

    /**
     * Bearer Token 前缀
     */
    public static final String BEARER_PREFIX = "Bearer ";

    /**
     * 用户ID请求头
     */
    public static final String USER_ID_HEADER = "X-User-Id";

    /**
     * 用户名请求头
     */
    public static final String USERNAME_HEADER = "X-Username";

    /**
     * 用户角色请求头
     */
    public static final String USER_ROLE_HEADER = "X-User-Role";

    // ========== 通用状态 ==========
    /**
     * 状态：启用
     */
    public static final Integer STATUS_ENABLED = 1;

    /**
     * 状态：禁用
     */
    public static final Integer STATUS_DISABLED = 0;

    /**
     * 状态：删除
     */
    public static final Integer STATUS_DELETED = -1;

    // ========== 工单状态 ==========
    /**
     * 工单状态：待处理
     */
    public static final String WORKORDER_STATUS_PENDING = "pending";

    /**
     * 工单状态：处理中
     */
    public static final String WORKORDER_STATUS_PROCESSING = "processing";

    /**
     * 工单状态：已解决
     */
    public static final String WORKORDER_STATUS_RESOLVED = "resolved";

    /**
     * 工单状态：已关闭
     */
    public static final String WORKORDER_STATUS_CLOSED = "closed";

    /**
     * 工单状态：已转派
     */
    public static final String WORKORDER_STATUS_TRANSFERRED = "transferred";

    // ========== 会话类型 ==========
    /** 会话类型：AI */
    public static final String SESSION_TYPE_AI = "ai";
    /** 会话类型：人工 */
    public static final String SESSION_TYPE_HUMAN = "human";

    // ========== 会话状态 ==========
    /**
     * 会话状态：等待中
     */
    public static final String SESSION_STATUS_WAITING = "waiting";

    /**
     * 会话状态：进行中
     */
    public static final String SESSION_STATUS_ACTIVE = "active";

    /**
     * 会话状态：已结束
     */
    public static final String SESSION_STATUS_CLOSED = "closed";

    // ========== 转人工来源 ==========
    /**
     * 转人工来源：访客手动点击「转人工」
     */
    public static final String TRANSFER_SOURCE_MANUAL = "manual";

    /**
     * 转人工来源：AI 依据会话内容自动判定发起
     */
    public static final String TRANSFER_SOURCE_AI = "ai";

    // ========== 客服在线状态 ==========
    /**
     * 在线（空闲可接待）：唯一计入可用人工客服池的状态
     */
    public static final String ONLINE_STATUS_ONLINE = "online";

    /**
     * 离线
     */
    public static final String ONLINE_STATUS_OFFLINE = "offline";

    /**
     * 忙碌
     */
    public static final String ONLINE_STATUS_BUSY = "busy";

    /**
     * 离开
     */
    public static final String ONLINE_STATUS_AWAY = "away";

    // ========== 客服心跳 ==========
    /**
     * 客服心跳超时时间（秒）。
     * 超过该时长没有收到心跳，就认为客服已经离开（关闭浏览器 / 断网），
     * 定时任务会将其 online 状态自动置为 offline，并在此期间的会话分配中被排除。
     * 前端上报间隔 30 秒，这里给 90 秒，可容忍连续 2 次上报失败（含浏览器后台标签页节流）。
     */
    public static final int STAFF_HEARTBEAT_TIMEOUT_SECONDS = 90;

    // ========== 系统配置键 ==========
    /**
     * AI 移交人工是否需要客服确认（true-弹确认框待客服确认；false-直接分配给空闲客服）
     */
    public static final String CONFIG_AI_TRANSFER_NEED_CONFIRM = "chat.ai_transfer_need_confirm";

    /**
     * 客服接入模式总开关（manual-客服手动接待；auto-系统自动分配）。
     * 覆盖所有「转人工」来源（访客手动 + AI 自动），决定排队会话是否由系统自动派单。
     */
    public static final String CONFIG_RECEPTION_MODE = "chat.reception_mode";

    /**
     * 接入模式：手动。所有转人工会话进入排队，由客服在工作台主动点「接待新客户」完成接入。
     */
    public static final String RECEPTION_MODE_MANUAL = "manual";

    /**
     * 接入模式：自动。系统每轮扫描把排队中的会话自动分配给空闲客服（AI 转人工仍受确认子开关约束）。
     */
    public static final String RECEPTION_MODE_AUTO = "auto";

    // ========== 消息类型 ==========
    /**
     * 发送者类型：客户
     */
    public static final String SENDER_TYPE_CUSTOMER = "customer";

    /**
     * 发送者类型：客服
     */
    public static final String SENDER_TYPE_STAFF = "staff";

    /**
     * 发送者类型：AI
     */
    public static final String SENDER_TYPE_AI = "ai";

    // ========== 聊天消息内容类型 ==========
    /**
     * 消息内容类型：纯文本（默认）
     */
    public static final String CONTENT_TYPE_TEXT = "TEXT";

    /**
     * 消息内容类型：图片。content/mediaUrl 字段存放图片访问 URL。
     */
    public static final String CONTENT_TYPE_IMAGE = "IMAGE";

    // ========== 消息已读状态（已读回执） ==========
    /**
     * 已读状态：未读。接收方尚未阅读该消息，发送方看到「未读」。
     */
    public static final Integer READ_STATUS_UNREAD = 0;

    /**
     * 已读状态：已读。接收方已阅读，发送方看到「已读」。
     * AI 消息落库时直接置为已读（AI 不产生回执需求）。
     */
    public static final Integer READ_STATUS_READ = 1;

    /**
     * 未读消息统计口径（也是「标记已读」的归属口径）：
     * 会话中 sender_type 不属于该角色的消息，即对该角色而言的「对方消息」。
     * 用于把 admin/staff 归一化为同一阅读者口径，避免管理员视角与客服视角不一致。
     */
    public static final String READER_ROLE_CUSTOMER = "customer";

    // ========== 工单优先级 ==========
    /**
     * 优先级：低
     */
    public static final String PRIORITY_LOW = "low";

    /**
     * 优先级：中
     */
    public static final String PRIORITY_MEDIUM = "medium";

    /**
     * 优先级：高
     */
    public static final String PRIORITY_HIGH = "high";

    /**
     * 优先级：紧急
     */
    public static final String PRIORITY_URGENT = "urgent";

    // ========== 登录锁定 ==========
    /** 最大登录失败次数 */
    public static final int LOGIN_MAX_FAIL_COUNT = 5;
    /** 锁定时间（分钟） */
    public static final int LOGIN_LOCK_MINUTES = 30;
    /** Redis登录失败计数前缀 */
    public static final String LOGIN_FAIL_COUNT_PREFIX = "login:fail:";
    /** Redis登录锁定前缀 */
    public static final String LOGIN_LOCK_PREFIX = "login:lock:";

    /** 已注销 JWT 的 Redis 黑名单前缀 */
    public static final String TOKEN_BLACKLIST_PREFIX = "token:blacklist:";

    // ========== 网关白名单路径 ==========
    /**
     * 白名单路径
     */
    public static final String[] WHITE_LIST_PATHS = {
            "/auth/login",
            "/auth/register",
            "/actuator/**"
    };
}
