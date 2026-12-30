import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

export const useChatStore = defineStore('chat', () => {
  // 雪花 ID 在前端始终按字符串处理，避免大整数精度丢失及数字/字符串比较不一致。
  const normalizeId = id => id == null ? null : String(id)

  // 已读状态归一化：后端 read_status 为 0/1，历史数据或本地乐观消息可能缺失，
  // 统一收敛为 0（未读）/ 1（已读），避免模板里出现 "undefined"/"" 之类的展示。
  const normalizeReadStatus = value => (Number(value) === 1 ? 1 : 0)

  // 会话列表
  const sessions = ref([])
  // 当前选中的会话ID
  const activeSessionId = ref(null)
  // 消息映射：{ sessionId: [messages] }
  const messagesMap = ref({})
  // 未读消息计数映射
  const unreadMap = ref({})
  // WebSocket 连接状态
  const wsConnected = ref(false)

  // 当前会话的消息列表
  const currentMessages = computed(() => {
    if (!activeSessionId.value) return []
    return messagesMap.value[activeSessionId.value] || []
  })

  // 当前选中的会话
  const activeSession = computed(() => {
    if (!activeSessionId.value) return null
    return sessions.value.find(s => s.id === activeSessionId.value) || null
  })

  // 总未读数
  const totalUnread = computed(() => {
    return Object.values(unreadMap.value).reduce((sum, count) => sum + count, 0)
  })

  // 设置会话列表
  function setSessions(list) {
    const previousUnread = { ...unreadMap.value }
    sessions.value = (list || []).map(session => ({
      ...session,
      id: normalizeId(session.id ?? session.sessionId),
      status: String(session.status || '').toUpperCase(),
      unread: normalizeId(session.id ?? session.sessionId) === activeSessionId.value
        ? 0
        : session.unread != null
          ? Number(session.unread) || 0
          : previousUnread[normalizeId(session.id ?? session.sessionId)] || 0
    }))
    sessions.value.forEach(session => {
      if (session.id != null) unreadMap.value[session.id] = session.unread
    })
  }

  // 新增会话
  function addSession(session) {
    const normalized = { ...session, id: normalizeId(session.id ?? session.sessionId), status: String(session.status || '').toUpperCase(), unread: Number(session.unread || 0) }
    const exists = sessions.value.find(s => s.id === normalized.id)
    if (!exists) {
      sessions.value.unshift(normalized)
      if (normalized.id != null) unreadMap.value[normalized.id] = normalized.unread
    }
  }

  // 设置当前会话
  function setActiveSession(sessionId) {
    const normalizedId = normalizeId(sessionId)
    activeSessionId.value = normalizedId
    // 清除该会话的未读数
    if (normalizedId != null) {
      unreadMap.value[normalizedId] = 0
      const session = sessions.value.find(item => item.id === normalizedId)
      if (session) session.unread = 0
    }
  }

  // 设置指定会话的未读数。
  // 用途：服务端确认「已读」后用它把本地角标校准为 0，让本地计数与后端保持一致。
  // 同步写回会话列表里的 unread，避免左列表红点与 unreadMap 出现偏差。
  function setSessionUnread(sessionId, count) {
    const normalizedSessionId = normalizeId(sessionId)
    if (normalizedSessionId == null) return
    const next = Math.max(0, Number(count) || 0)
    unreadMap.value[normalizedSessionId] = next
    const session = sessions.value.find(item => item.id === normalizedSessionId)
    if (session) session.unread = next
  }

  // 把某会话中「由指定角色发出」的消息批量标记为已读（收到 message_read 回执时调用）。
  // senders 传角色数组，如 ['staff'] = 对方读了我方（客服）发出的消息。
  // readStatus 只允许 0 → 1 不可回退，与 addMessage 的字段合并策略保持一致；
  // 同时兼容后端历史的 sender 字段与前端统一的 senderType 字段。
  function markMessagesReadBySender(sessionId, senders = []) {
    const normalizedSessionId = normalizeId(sessionId)
    if (normalizedSessionId == null) return
    const list = messagesMap.value[normalizedSessionId]
    if (!Array.isArray(list) || list.length === 0) return
    const wanted = new Set((Array.isArray(senders) ? senders : [senders])
      .map(s => String(s || '').toLowerCase())
      .filter(Boolean))
    if (wanted.size === 0) return
    list.forEach(msg => {
      const role = String(msg.senderType || msg.sender || '').toLowerCase()
      if (wanted.has(role) && normalizeReadStatus(msg.readStatus) === 0) {
        msg.readStatus = 1
      }
    })
  }

  // 添加消息
  // opts.fromSelf=true 表示这条消息是我自己发出的（不计入我的未读）：
  // 未读的含义是「待我查看的对方消息」，把自己发的消息算进未读会让会话列表冒出假红点。
  function addMessage(sessionId, message, opts = {}) {
    const normalizedSessionId = normalizeId(sessionId)
    if (normalizedSessionId == null) return
    if (!messagesMap.value[normalizedSessionId]) {
      messagesMap.value[normalizedSessionId] = []
    }
    const list = messagesMap.value[normalizedSessionId]
    // 去重：同 id 的消息只保留一条。
    // 场景：客服本地乐观追加一条后，后端保存完会通过 WebSocket 回推同一条；
    // 若不去重，界面上会出现两条一模一样的气泡（内部备注尤其明显）。
    if (message && message.id != null) {
      const existIndex = list.findIndex(item => String(item.id) === String(message.id))
      if (existIndex >= 0) {
        // 已存在则只做字段合并（补 contentType/pending 等），不重复插入、不重复计未读
        const previous = list[existIndex]
        const merged = { ...previous, ...message }
        // 已读状态只允许 0 → 1 不可回退：服务端重推的同 id 消息可能仍带 readStatus=0，
        // 若直接覆盖会把已显示「已读」的气泡打回「未读」，造成发送方看到的状态错乱。
        merged.readStatus = Math.max(normalizeReadStatus(previous.readStatus), normalizeReadStatus(message.readStatus))
        list[existIndex] = merged
        return
      }
    }
    list.push({
      ...message,
      readStatus: normalizeReadStatus(message.readStatus),
      timestamp: message.timestamp || Date.now()
    })

    // 如果不是当前会话、且消息来自对方，增加未读数
    if (normalizedSessionId !== activeSessionId.value && !opts.fromSelf) {
      unreadMap.value[normalizedSessionId] = (unreadMap.value[normalizedSessionId] || 0) + 1
    }

    // 更新会话的最后消息
    const session = sessions.value.find(s => s.id === normalizedSessionId)
    if (session) {
      // 图片消息在会话列表里统一显示为占位文案，避免把图片 URL 当正文
      session.lastMessage = message.contentType === 'IMAGE' ? '[图片]' : message.content
      session.lastTime = message.timestamp || Date.now()
      session.unread = unreadMap.value[normalizedSessionId] || 0
    }
  }

  // 更新指定消息，用于服务端确认消息 ID 和撤回事件同步。
  function updateMessage(sessionId, messageId, patch) {
    const normalizedSessionId = normalizeId(sessionId)
    const list = messagesMap.value[normalizedSessionId] || []
    const index = list.findIndex(item => String(item.id) === String(messageId))
    if (index < 0) return
    list[index] = { ...list[index], ...patch }

    const session = sessions.value.find(s => s.id === normalizedSessionId)
    const last = list[list.length - 1]
    if (session && last && String(last.id) === String(messageId)) {
      session.lastMessage = last.content
      session.lastTime = last.timestamp
    }
  }

  function removeMessage(sessionId, messageId) {
    const normalizedSessionId = normalizeId(sessionId)
    const list = messagesMap.value[normalizedSessionId] || []
    messagesMap.value[normalizedSessionId] = list.filter(item => String(item.id) !== String(messageId))
  }

  // 设置历史消息
  function setHistoryMessages(sessionId, messages) {
    const normalizedSessionId = normalizeId(sessionId)
    if (normalizedSessionId != null) messagesMap.value[normalizedSessionId] = messages || []
  }

  /**
   * 用服务端历史消息「校正」本地会话消息（WS 断线重连、页面切回时补同步）。
   *
   * <p>为什么需要它：浏览器把后台标签页的 WebSocket 节流/挂起时，期间的推送会整体丢失，
   * WS 组件的自动重连只会重新 JOIN、不会补历史，于是界面永久缺消息（表现为「消息没同步」）。
   *
   * <p>合并规则：
   * ① 服务端是唯一权威，本地缺失的消息补齐（解决丢消息）；
   * ② 已读状态只升不降——刚落地的回执不能被一次历史拉取回退成「未读」；
   * ③ 本地尚未落库的乐观消息（无 id 或服务端还没这条）保留在末尾，不会被覆盖删除。
   */
  function syncHistoryMessages(sessionId, serverMessages) {
    const normalizedSessionId = normalizeId(sessionId)
    if (normalizedSessionId == null) return
    const current = messagesMap.value[normalizedSessionId] || []
    const server = (serverMessages || []).map(m => ({ ...m, readStatus: normalizeReadStatus(m.readStatus) }))
    const serverIds = new Set(server.map(m => String(m.id)))
    const localById = new Map()
    const localOnly = []
    current.forEach(m => {
      if (m && m.id != null && serverIds.has(String(m.id))) localById.set(String(m.id), m)
      else localOnly.push(m)
    })
    const merged = server.map(m => {
      const local = localById.get(String(m.id))
      if (!local) return m
      // 保留本地字段（如毫秒 timestamp），服务端字段覆盖，已读状态取两者较大值
      return { ...local, ...m, readStatus: Math.max(normalizeReadStatus(m.readStatus), normalizeReadStatus(local.readStatus)) }
    })
    messagesMap.value[normalizedSessionId] = [...merged, ...localOnly]
  }

  // 更新会话状态
  function updateSessionStatus(sessionId, status) {
    const normalizedSessionId = normalizeId(sessionId)
    const session = sessions.value.find(s => s.id === normalizedSessionId)
    if (session) {
      session.status = String(status || '').toUpperCase()
    }
  }

  // 移除会话
  function removeSession(sessionId) {
    const normalizedSessionId = normalizeId(sessionId)
    sessions.value = sessions.value.filter(s => s.id !== normalizedSessionId)
    delete messagesMap.value[normalizedSessionId]
    delete unreadMap.value[normalizedSessionId]
    if (activeSessionId.value === normalizedSessionId) {
      activeSessionId.value = null
    }
  }

  // 设置 WebSocket 连接状态
  function setWsConnected(status) {
    wsConnected.value = status
  }

  // 清空所有数据
  function clearAll() {
    sessions.value = []
    activeSessionId.value = null
    messagesMap.value = {}
    unreadMap.value = {}
    wsConnected.value = false
  }

  return {
    sessions,
    activeSessionId,
    messagesMap,
    unreadMap,
    wsConnected,
    currentMessages,
    activeSession,
    totalUnread,
    setSessions,
    addSession,
    setActiveSession,
    addMessage,
    updateMessage,
    markMessagesReadBySender,
    setSessionUnread,
    removeMessage,
    setHistoryMessages,
    syncHistoryMessages,
    updateSessionStatus,
    removeSession,
    setWsConnected,
    clearAll
  }
})
