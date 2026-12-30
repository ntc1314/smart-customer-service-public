import request from './request'

function pageParams(params = {}) {
  const { page, pageSize, dateRange, ...rest } = params
  return { ...rest, current: page ?? params.current, size: pageSize ?? params.size, status: rest.status?.toLowerCase(), type: rest.type?.toLowerCase() }
}
function viewSession(session) {
  return { ...session, id: session.sessionId, status: session.status?.toUpperCase(), source: session.channel === 'ai_transfer' ? 'AI_TRANSFER' : 'DIRECT', startTime: session.createTime, lastTime: session.lastMessageTime || session.createTime }
}
function viewMessage(message) {
  return { ...message, sender: message.senderType, timestamp: message.createTime }
}

export const getSessionList = (params) => request({ url: '/chat/session', method: 'get', params: pageParams(params) }).then(res => ({ ...res, data: { ...res.data, records: (res.data?.records || []).map(viewSession) } }))
export const getSessionStats = (params) => request({ url: '/chat/session/stats', method: 'get', params })
export const getSessionMessages = (sessionId) => request({ url: `/chat/message/${sessionId}`, method: 'get' }).then(res => ({ ...res, data: (res.data || []).map(viewMessage) }))
export const createChatSession = (data = {}) => request({ url: '/chat/session', method: 'post', data })
export const sendMessage = (data) => request({ url: '/chat/message', method: 'post', data: { ...data, senderType: data.senderType || data.sender } })
export const endSession = (sessionId) => request({ url: `/chat/session/${sessionId}/close`, method: 'put' })
export const deleteSession = (sessionId) => request({ url: `/chat/session/${sessionId}`, method: 'delete' })
export const deleteMessage = (id) => request({ url: `/chat/message/${id}`, method: 'delete' })
export const recallMessage = (id) => request({ url: `/chat/message/${id}/recall`, method: 'put' })
/**
 * 标记会话内「我收到的」消息为已读（幂等）。
 * 服务端只在真的把未读变成已读时才回执广播，重复调用不会产生额外副作用。
 * 返回 { unread: 0, affected: 本次标记条数 }。
 */
export const markSessionRead = (sessionId) => request({ url: `/chat/message/${sessionId}/read`, method: 'post' })
/** 查询会话对我的未读消息数（未读角标兜底，避免只依赖本地计数） */
export const getSessionUnreadCount = (sessionId) => request({ url: `/chat/message/${sessionId}/unread-count`, method: 'get' })
// source: manual-访客手动点转人工（默认）；ai-AI 自动判定转人工
export const transferToHuman = (sessionId, source = 'manual') => request({ url: `/chat/session/${sessionId}/transfer-human`, method: 'put', params: { source } })
export const getQueueStatus = (sessionId) => request({ url: `/chat/session/${sessionId}/queue-status`, method: 'get' })
// 客服处理 AI 自动转人工的确认请求：accepted=true 确认接入，false 拒绝移交
export const confirmAiTransfer = (sessionId, staffId, staffName = '', accepted = true) => request({ url: `/chat/session/${sessionId}/ai-transfer/confirm`, method: 'post', data: { staffId, staffName, accepted } })
// 访客放弃排队 / 关闭对话窗口：清理客服工作台的排队记录
export const cancelQueue = (sessionId) => request({ url: `/chat/session/${sessionId}/queue/cancel`, method: 'post' })
// 客服工作台排队列表：只取真正转过人工的会话（type=human），避免纯 AI 会话混入排队
export const getWaitingQueue = () => request({ url: '/chat/session', method: 'get', params: { status: 'waiting', type: 'human', current: 1, size: 100 } }).then(res => ({ ...res, data: { ...res.data, records: (res.data?.records || []).map(viewSession) } }))
export const transferSession = (sessionId, staffId, staffName = '') => request({ url: `/chat/session/${sessionId}/assign`, method: 'put', data: { staffId, staffName } })
/** 内部备注：仅客服/管理员可见，不推送给客户（#7 转接协同） */
export const sendInternalNote = (sessionId, content, senderId) => request({ url: '/chat/message/internal', method: 'post', data: { sessionId, content, senderId } })

/* ===== 会话质检（#8）===== */
/** 质检列表（可按复核状态/客服/等级筛选） */
export const getQualityList = (params) => request({ url: '/chat/quality', method: 'get', params })
/** 对指定会话执行质检 */
export const analyzeQuality = (sessionId) => request({ url: `/chat/quality/analyze/${sessionId}`, method: 'post' })
/** 批量质检最近结束的会话 */
export const analyzeRecentQuality = (limit = 20) => request({ url: '/chat/quality/analyze-recent', method: 'post', params: { limit } })
/** 人工复核 */
export const reviewQuality = (id, data) => request({ url: `/chat/quality/${id}/review`, method: 'post', data })
export const acceptSession = (sessionId, staffId, staffName = '') => request({ url: `/chat/session/${sessionId}/accept`, method: 'put', data: { staffId, staffName } })
export const getChatHistory = (params) => getSessionList(params)
/** 话术库：keyword 命中标题/内容/标签 */
export const getQuickReplies = (keyword) => request({ url: '/auth/config/quick-replies', method: 'get', params: keyword ? { keyword } : {} })
/** 新增/更新一条话术（仅管理员） */
export const saveQuickReply = (data) => request({ url: '/auth/config/quick-replies', method: 'post', data })
/** 删除一条话术（仅管理员） */
export const deleteQuickReply = (id) => request({ url: `/auth/config/quick-replies/${id}`, method: 'delete' })

/**
 * 上传聊天图片。使用 multipart/form-data，axios 会自动设置正确的 Content-Type。
 * 返回 { url, contentType }，随后由调用方以「图片消息」形式经 WebSocket/REST 发出。
 */
export const uploadChatImage = (file) => {
  const formData = new FormData()
  formData.append('file', file)
  return request({ url: '/chat/upload', method: 'post', data: formData })
}
