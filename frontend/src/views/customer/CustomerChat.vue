<template>
  <div class="customer-chat">
    <el-card class="chat-card">
      <template #header>
        <div class="chat-header">
          <span>在线咨询</span>
          <span v-if="modelHint" class="model-hint" :title="modelHint">当前：{{ modelHint }}</span>
          <span v-if="sessionStatusKey === 'closed'" style="color: var(--app-text-mute); font-size: 13px;">已结束</span>
          <el-tag v-else-if="sessionStatusKey === 'active' && session?.type === 'human'" type="warning">人工客服</el-tag>
          <el-tag v-else-if="sessionStatusKey === 'waiting' && session?.type === 'human'" type="warning">等待客服</el-tag>
          <el-tag v-else type="success">AI 客服</el-tag>
        </div>
      </template>
      <el-alert v-if="queueStatus.waiting" class="queue-alert" type="warning" :closable="false" show-icon>
        <template #title>
          <div class="queue-status">
            <span>已进入人工排队</span>
            <span v-if="queueStatus.position">当前排队第 <strong>{{ queueStatus.position }}</strong> 位，前面还有 <strong>{{ queueStatus.aheadCount }}</strong> 位</span>
            <span v-else>正在获取最新排队位置...</span>
            <span v-if="estimatedWaitText" class="queue-eta">{{ estimatedWaitText }}</span>
            <span v-if="queueStatus.queueSize" class="queue-total">当前队列 {{ queueStatus.queueSize }} 人</span>
          </div>
        </template>
      </el-alert>
      <el-alert v-else-if="servedByStaff" class="queue-alert" type="success" :closable="false" show-icon>
        <template #title>
          <div class="queue-status">
            <span>人工客服已接入，请开始对话<template v-if="session?.staffAccount">【客服账号：{{ session.staffAccount }}】</template><template v-else-if="session?.staffName">【客服：{{ session.staffName }}】</template></span>
          </div>
        </template>
      </el-alert>
      <div ref="messageBox" class="message-box">
        <el-empty v-if="messages.length === 0" description="请输入您的问题" />
        <div v-for="message in messages" :key="message.id || message.localId" class="message" :class="message.senderType === 'customer' ? 'mine' : 'theirs'">
          <div class="message-sender">{{ message.senderType === 'customer' ? '我' : message.senderType === 'ai' ? 'AI 客服' : '人工客服' }}</div>
          <el-tag v-if="message.senderType === 'ai' && message.source" size="small" type="info">{{ sourceLabel(message.source) }}</el-tag>
          <div class="message-content" :class="{ recalled: message.recalled }">
            <template v-if="message.recalled">消息已撤回</template>
            <el-image v-else-if="isImageMessage(message)" :src="imageSrc(message)" :preview-src-list="[imageSrc(message)]" fit="cover" class="message-image" />
            <span v-else>{{ message.content }}</span>
          </div>
          <div v-if="message.senderType === 'customer' && message.id && !message.recalled" class="message-actions">
            <el-button link type="warning" size="small" @click.stop="recallOwnMessage(message)">撤回</el-button>
          </div>
          <!-- 已读回执：只对「我发出的消息」展示，状态以服务端 read_status 为准 -->
          <div
            v-if="readReceiptText(message)"
            class="read-receipt"
            :class="{ 'is-read': isMessageRead(message) }"
          >{{ readReceiptText(message) }}</div>
        </div>
      </div>
      <div class="actions"><el-button size="small" @click="handleTransfer" :disabled="!session || session.type === 'human' || isSessionClosed">转人工</el-button><el-button v-if="!session || !isSessionClosed" size="small" @click="handleClose" :disabled="!session">结束会话</el-button><el-button v-else type="primary" size="small" @click="restartSession">重新咨询</el-button></div>
      <div class="composer">
        <el-input v-model="draft" type="textarea" :rows="3" maxlength="1000" show-word-limit :placeholder="isSessionClosed ? '点击上方「重新咨询」开始新对话' : '按 Enter 发送，Shift+Enter 换行'" @keydown="handleInputKeydown" :disabled="!session || isSessionClosed" />
        <div class="composer-actions">
          <el-button :icon="Picture" :loading="uploading" :disabled="!session || isSessionClosed" @click="triggerImagePicker" title="发送图片">图片</el-button>
          <el-button type="primary" :loading="sending" :disabled="!draft.trim() || !session || isSessionClosed" @click="send">发送</el-button>
        </div>
        <input ref="imageInput" type="file" accept="image/*" style="display:none" @change="onImageSelected" />
      </div>
    </el-card>
    <el-card v-if="closedSession" class="feedback-card">
      <template #header>服务评价</template>
      <el-rate v-model="feedback.satisfaction" /><el-input v-model="feedback.comment" type="textarea" :rows="2" placeholder="评价内容（可选）" /><el-button type="primary" :loading="feedbackLoading" @click="submitFeedback">提交评价</el-button>
    </el-card>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Picture } from '@element-plus/icons-vue'
import { createChatSession, endSession, getQueueStatus, getSessionMessages, markSessionRead, recallMessage, sendMessage, transferToHuman, cancelQueue, uploadChatImage } from '@/api/chat'
import { feedbackApi } from '@/api/feedback'
import { getAiConfigSummary } from '@/api/ai'
import { createChatWebSocket } from '@/utils/websocket'

const session = ref(null), messages = ref([]), draft = ref(''), sending = ref(false), closedSession = ref(null), feedbackLoading = ref(false)
const imageInput = ref(null), uploading = ref(false)
const feedback = reactive({ satisfaction: 0, comment: '' })
const queueStatus = reactive({ waiting: false, position: null, aheadCount: 0, queueSize: 0 })
// 预计等待时长：按队列中前面的人数 × 单会话平均处理时长估算。
// 企业做法通常取历史平均处理时长（AHT），此处用固定经验值 3 分钟/位，
// 避免客户干等却不知道要等多久。
const AVG_HANDLE_MINUTES = 3
const estimatedWaitText = computed(() => {
  if (!queueStatus.waiting) return ''
  const ahead = queueStatus.aheadCount || 0
  if (ahead <= 0) return '即将为您接入，请稍候'
  const minutes = Math.max(1, Math.round(ahead * AVG_HANDLE_MINUTES))
  return `预计等待约 ${minutes} 分钟`
})
// 人工客服已接入（human + active）时显示绿色提示
const servedByStaff = computed(() => String(session.value?.type || '').toLowerCase() === 'human'
  && String(session.value?.status || '').toLowerCase() === 'active')
// 当前会话状态（用于标签/按钮渲染）：closed > active > waiting > ai
const sessionStatusKey = computed(() => {
  const status = String(session.value?.status || '').toLowerCase()
  if (status === 'closed') return 'closed'
  const type = String(session.value?.type || '').toLowerCase()
  if (status === 'active' && type === 'human') return 'active'
  if (status === 'waiting' && type === 'human') return 'waiting'
  return 'ai'
})
const isSessionClosed = computed(() => sessionStatusKey.value === 'closed')
const messageBox = ref(null)
let ws, queueTimer, queueMonitorStopped = false
const user = () => JSON.parse(localStorage.getItem('userInfo') || '{}')
// 当前生效的大模型（只读摘要，拉取失败就不展示，不影响聊天本身）
const aiSummary = reactive({ enabled: false, model: '', provider: '', hasKey: false })
const modelHint = computed(() => {
  if (!aiSummary.enabled || !aiSummary.model) return '知识库模式'
  return aiSummary.provider ? `${aiSummary.provider} · ${aiSummary.model}` : aiSummary.model
})
async function loadAiSummary() {
  try {
    const result = await getAiConfigSummary()
    Object.assign(aiSummary, {
      enabled: result.data?.enabled === true,
      model: result.data?.model || '',
      provider: result.data?.provider || '',
      hasKey: result.data?.hasKey === true
    })
  } catch (error) {
    // 摘要只用于展示，失败时保持为空，头部不渲染该提示
  }
}
function scrollDown() { nextTick(() => { if (messageBox.value) messageBox.value.scrollTop = messageBox.value.scrollHeight }) }
function sourceLabel(source) {
  // 方案 X：只给用户看真正关心的两种回答来源；系统固定回复（META/NONE/I5）隐藏标签。
  // LLM/HYBRID 走 I3 混合检索主通道（TF-IDF 召回 + LLM Rerank + LLM 生成），仍由大模型作答。
  if (source === 'LLM' || source === 'HYBRID') return '大模型回答'
  if (source === 'TFIDF') return '知识库降级回答'
  if (source === 'META' || source === 'NONE' || source === 'I5') return '' // 系统固定回复：不显示标签
  return '兜底回答' // 其它未知来源 → 兜底（极少出现）
}
function isHumanWaiting() {
  return String(session.value?.type || '').toLowerCase() === 'human'
    && String(session.value?.status || '').toLowerCase() === 'waiting'
}
function resetQueueStatus() {
  Object.assign(queueStatus, { waiting: false, position: null, aheadCount: 0, queueSize: 0 })
}
function stopQueueMonitor() {
  queueMonitorStopped = true
  if (queueTimer) {
    window.clearInterval(queueTimer)
    queueTimer = null
  }
}
function applyQueueStatus(data) {
  if (!data) return
  Object.assign(queueStatus, {
    waiting: data.waitingForStaff === true,
    position: data.queuePosition ?? null,
    aheadCount: data.aheadCount ?? 0,
    queueSize: data.queueSize ?? 0
  })
  if (data.status) session.value.status = data.status
}
async function refreshQueueStatus() {
  const sessionId = session.value?.sessionId
  if (!sessionId || !isHumanWaiting() || queueMonitorStopped) {
    stopQueueMonitor()
    resetQueueStatus()
    return
  }
  try {
    const result = await getQueueStatus(sessionId)
    // 请求在途期间客服已接入/会话已结束（WS 事件已停止轮询），丢弃这个过期响应，
    // 避免排队提示被旧状态重新点亮后由于定时器已清而永久卡住。
    if (queueMonitorStopped) return
    if (sessionId !== session.value?.sessionId) return
    applyQueueStatus(result.data)
    if (!queueStatus.waiting) stopQueueMonitor()
  } catch (error) {
    // 保留上一次成功的排队数字，避免短暂网络波动导致提示消失。
  }
}
function startQueueMonitor() {
  stopQueueMonitor()
  if (!isHumanWaiting()) {
    resetQueueStatus()
    return
  }
  queueMonitorStopped = false
  queueStatus.waiting = true
  refreshQueueStatus()
  queueTimer = window.setInterval(refreshQueueStatus, 3000)
}
// 历史消息兜底排序：后端按 createTime 升序，但 create_time 是秒精度、同秒消息排序不稳，
// 这里再用 id 兜底，保证"客户消息在上、AI 回复在下"的顺序恒定（与实时 WS push 一致）。
function sortMessages(list) {
  if (!list || !list.length) return list || []
  return list.slice().sort((a, b) => {
    const idA = a.id == null ? 0 : Number(a.id)
    const idB = b.id == null ? 0 : Number(b.id)
    if (idA !== idB) return idA - idB
    const tA = new Date(a.createTime || a.timestamp).getTime() || 0
    const tB = new Date(b.createTime || b.timestamp).getTime() || 0
    return tA - tB
  })
}

// ── 已读回执 ────────────────────────────────────────────────────────────────

function isMessageRead(message) {
  return Number(message && message.readStatus) === 1
}

/**
 * 是否展示「已读/未读」。
 * 只对「我发出、且已落库」的消息展示：pending 中的本地消息尚未拿到服务端 id，
 * 此时标注「未读」会让人误以为对方已看到，故不展示。
 */
function showReadReceipt(message) {
  if (!message || !message.id || message.pending) return false
  if (String(message.senderType || '').toLowerCase() !== 'customer') return false
  if (message.recalled) return false
  return true
}

function readReceiptText(message) {
  if (!showReadReceipt(message)) return ''
  return isMessageRead(message) ? '已读' : '未读'
}

/** 客服已读回执到达时，本地把我发出的消息立即刷成已读（无需重新拉取历史） */
function markOwnMessagesRead() {
  let changed = false
  const next = messages.value.map(item => {
    if (String(item.senderType || '').toLowerCase() === 'customer'
        && !item.pending
        && Number(item.readStatus || 0) !== 1) {
      changed = true
      return { ...item, readStatus: 1 }
    }
    return item
  })
  if (changed) messages.value = next
}

let markReadTimer = null

/** 上报已读（节流）：连收多条消息只打一次请求；后端本身幂等，重复请求也无副作用 */
function scheduleMarkRead(sessionId) {
  if (!sessionId) return
  if (markReadTimer) clearTimeout(markReadTimer)
  markReadTimer = setTimeout(() => {
    markReadTimer = null
    markSessionReadNow(sessionId)
  }, 400)
}

/**
 * 立即上报已读。「开着页面但没在看」不算已读：页面不可见或会话已结束时不上报，
 * 等用户真正回到页面由 visibilitychange 兜底补标。
 */
function markSessionReadNow(sessionId) {
  if (!sessionId || document.hidden || isSessionClosed.value) return
  markSessionRead(sessionId).catch(() => {
    // 标记失败不影响聊天：可能是网络抖动，下次打开会话/收到消息时会重试
  })
}

/**
 * 补同步历史消息（WS 重连成功 / 页面重新可见时调用）。
 *
 * <p>浏览器会节流甚至挂起后台标签页的 WebSocket，丢失的推送不会自动重放，
 * 只能靠历史接口补齐；同时把「我发出的消息」的已读状态按服务端校正回来
 * （否则客服已读的回执丢失后，消息会永久停在「未读」）。
 */
async function resyncMessages() {
  const sessionId = session.value?.sessionId
  if (!sessionId || isSessionClosed.value) return
  try {
    const res = await getSessionMessages(sessionId)
    const server = sortMessages(res.data)
    const serverIds = new Set(server.map(m => String(m.id)))
    // 本地尚未落库的乐观消息（发送中）保留在末尾，避免刚发出的消息被历史覆盖掉
    const localOnly = messages.value.filter(m => !m.id || !serverIds.has(String(m.id)))
    const localById = new Map(messages.value.filter(m => m.id != null).map(m => [String(m.id), m]))
    const merged = server.map(m => {
      const local = localById.get(String(m.id))
      const serverRead = Number(m.readStatus) === 1 ? 1 : 0
      if (!local) return { ...m, readStatus: serverRead }
      // 已读状态只升不降：刚落地的回执不能被一次历史拉取回退成「未读」
      return { ...local, ...m, readStatus: Math.max(serverRead, Number(local.readStatus) === 1 ? 1 : 0) }
    })
    messages.value = [...merged, ...localOnly]
  } catch (e) {
    // 静默：补同步失败不影响正在进行的对话，下次可见/重连时还会再试
  }
}

function handleVisibilityChange() {
  if (document.hidden) return
  markSessionReadNow(session.value?.sessionId)
  resyncMessages()
}

async function start(forceNew = false) {
  const info = user()
  // forceNew=false（刷新页面）：后端复用最近的 closed 历史会话，不自动复用 active，避免"被接入人工"。
  // forceNew=true（点「重新咨询」）：强制创建全新 AI 会话。
  const result = await createChatSession({ customerName: info.realName || info.username, channel: 'web', forceNew })
  session.value = result.data
  // closed 会话只显示历史消息，不连 WS、不启动排队监听，避免触发客服端 NEW_SESSION 推送
    if (String(session.value.status || '').toLowerCase() === 'closed') {
      const history = await getSessionMessages(session.value.sessionId)
      messages.value = sortMessages(history.data)
      closedSession.value = session.value
    return
  }
    const history = await getSessionMessages(session.value.sessionId)
    messages.value = sortMessages(history.data)
    startQueueMonitor()
    // 进入会话即把客服发来的历史消息标记为已读（后端幂等：无未读时影响 0 行、不广播回执）
    markSessionReadNow(session.value.sessionId)
  ws = createChatWebSocket({
    onOpen: () => {
      ws.joinSession(session.value.sessionId)
      // 重连成功后补拉历史：断线期间丢失的消息与已读回执只能靠历史接口补齐
      resyncMessages()
    },
    onMessage: handleMessage,
    onError: () => ElMessage.error('聊天连接失败')
  })
  ws.connect()
}
function handleMessage(data) {
  const type = String(data.type || data.eventType || '').toLowerCase()
  if (type === 'message_read' && data.sessionId === session.value?.sessionId) {
    // 客服读了我发的消息 → 把我发出的气泡刷成「已读」。
    // 只认 readerRole=staff（我自己触发的已读广播 readerRole=customer，必须忽略，
    // 否则刚发出的消息会立刻显示「已读」）。
    if (String(data.readerRole || '').toLowerCase() === 'staff') markOwnMessagesRead()
    return
  }
  if (type === 'message_recalled' && data.sessionId === session.value?.sessionId) {
    const index = messages.value.findIndex(item => String(item.id) === String(data.id))
    if (index >= 0) {
      messages.value[index] = { ...messages.value[index], content: data.content || '消息已撤回', recalled: true, recalledAt: data.recalledAt }
    }
    return
  }
  if (type === 'chat' && data.sessionId === session.value?.sessionId) {
    const senderType = data.senderType || (String(data.from).match(/^\d+$/) ? 'staff' : data.from)
    const duplicate = messages.value.findIndex(item => item.id && data.id && String(item.id) === String(data.id))
    const pending = messages.value.findIndex(item => item.pending && item.senderType === senderType && item.content === data.content)
    const normalized = { ...data, senderType, timestamp: data.timestamp || (data.createTime ? new Date(data.createTime).getTime() : Date.now()) }
    if (duplicate >= 0) {
      messages.value[duplicate] = { ...messages.value[duplicate], ...normalized, pending: false }
    } else if (pending >= 0) {
      messages.value[pending] = { ...messages.value[pending], ...normalized, pending: false }
    } else {
      messages.value.push({ ...normalized, localId: `${Date.now()}-${Math.random()}` })
    }
    scrollDown()
    // 正在看这个会话：对方（客服/AI）刚发来的消息立即上报已读；
    // 页面不可见或已结束会话时不上报，避免「没看却显示已读」。
    if (String(senderType).toLowerCase() !== 'customer') {
      scheduleMarkRead(session.value?.sessionId)
    }
  }
  if (type === 'session' && data.session) { session.value = data.session; startQueueMonitor() }
  if (type === 'transfer' && data.sessionId === session.value?.sessionId) {
    session.value.type = 'human'
    session.value.status = 'waiting'
    startQueueMonitor()
    ElMessage.info(data.message || '已进入人工排队')
  }
  if (type === 'session_updated' && data.sessionId === session.value?.sessionId) {
    if (data.status) session.value.status = data.status
    if (data.sessionType) session.value.type = data.sessionType
    // 同步客服账号/姓名到 session，供顶部绿色提示条常驻展示「人工客服已接入【客服账号：xx】」
    if (data.staffAccount) session.value.staffAccount = data.staffAccount
    if (data.staffName) session.value.staffName = data.staffName
    if (data.action === 'accepted' || data.action === 'assigned') {
      stopQueueMonitor()
      resetQueueStatus()
      // 接入成功提示固定携带接入客服账号
      ElMessage.success(data.staffAccount
        ? `人工客服已接入，请开始对话【客服账号：${data.staffAccount}】`
        : (data.staffName ? `人工客服已接入，请开始对话【客服：${data.staffName}】` : '人工客服已接入，请开始对话'))
    } else if (data.action === 'closed') {
      stopQueueMonitor()
      resetQueueStatus()
      ElMessage.info('会话已结束')
    }
  }
  if (type === 'ticket_created' && data.sessionId === session.value?.sessionId) { ElMessage.info(data.message || '已自动创建工单，请查看我的工单') }
}
async function send() {
  if (!draft.value.trim() || !session.value || sending.value) return
  const content = draft.value.trim()
  const senderId = user().id || user().userId
  draft.value = ''
  sending.value = true
  const localId = `local-${Date.now()}-${Math.random()}`
  messages.value.push({ localId, content, senderType: 'customer', senderId, timestamp: Date.now(), pending: true })
  scrollDown()
  try {
    const payload = { type: 'CHAT', sessionId: session.value.sessionId, content, senderType: 'customer', senderId, from: senderId, timestamp: Date.now() }
    const sent = ws?.send(payload)
    if (!sent) {
      const result = await sendMessage({ sessionId: session.value.sessionId, content, senderType: 'customer', senderId })
      const index = messages.value.findIndex(item => item.localId === localId)
      if (index >= 0) messages.value[index] = { ...result.data, senderType: 'customer', timestamp: Date.now(), pending: false }
    }
  } catch (error) {
    messages.value = messages.value.filter(item => item.localId !== localId)
    ElMessage.error(error.message || '消息发送失败，请重试')
  } finally {
    sending.value = false
  }
}
// 判断消息是否为图片（contentType=IMAGE，或仅有 mediaUrl 的兼容情况）
function isImageMessage(message) {
  if (!message) return false
  if (message.contentType === 'IMAGE') return true
  return !message.content && !!message.mediaUrl
}
// 取图片消息可访问的 URL（content 与 mediaUrl 任一即可）
function imageSrc(message) {
  return message.content || message.mediaUrl
}
function triggerImagePicker() {
  if (!session.value || isSessionClosed.value) return
  imageInput.value?.click()
}
async function onImageSelected(event) {
  const file = event.target.files && event.target.files[0]
  // 重置 input，保证同一文件可连续选择
  event.target.value = ''
  if (!file) return
  await sendImage(file)
}
async function sendImage(file) {
  if (!session.value || isSessionClosed.value || uploading.value) return
  uploading.value = true
  try {
    const res = await uploadChatImage(file)
    const url = res.data?.url
    if (!url) throw new Error('上传未返回图片地址')
    const senderId = user().id || user().userId
    const localId = `local-${Date.now()}-${Math.random()}`
    messages.value.push({ localId, content: url, contentType: 'IMAGE', mediaUrl: url, senderType: 'customer', senderId, timestamp: Date.now(), pending: true })
    scrollDown()
    const payload = { type: 'CHAT', sessionId: session.value.sessionId, content: url, contentType: 'IMAGE', mediaUrl: url, senderType: 'customer', senderId, from: senderId, timestamp: Date.now() }
    const sent = ws?.send(payload)
    if (!sent) {
      const result = await sendMessage({ sessionId: session.value.sessionId, content: url, contentType: 'IMAGE', mediaUrl: url, senderType: 'customer', senderId })
      const index = messages.value.findIndex(item => item.localId === localId)
      if (index >= 0) messages.value[index] = { ...result.data, senderType: 'customer', timestamp: Date.now(), pending: false }
    }
  } catch (error) {
    ElMessage.error(error?.message || '图片发送失败，请重试')
  } finally {
    uploading.value = false
  }
}
function handleInputKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    send()
  }
}
async function recallOwnMessage(message) {
  try {
    await ElMessageBox.confirm('撤回后双方将看到“消息已撤回”，确定继续吗？', '撤回消息', { type: 'warning', confirmButtonText: '撤回', cancelButtonText: '取消' })
    const result = await recallMessage(message.id)
    const index = messages.value.findIndex(item => String(item.id) === String(message.id))
    if (index >= 0) messages.value[index] = { ...messages.value[index], ...(result.data || {}), content: '消息已撤回', recalled: true }
    ElMessage.success('消息已撤回')
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '撤回消息失败')
  }
}
async function handleTransfer() {
  try {
    // 访客手动点击转人工：统一进入人工排队，由客服在工作台点「接待新客户」接入
    const result = await transferToHuman(session.value.sessionId, 'manual')
    const data = result.data || {}
    session.value.type = 'human'
    session.value.status = data.status || 'waiting'
    applyQueueStatus(data)
    if (data.connected) {
      // 已自动分配空闲客服，直接进入人工接待
      stopQueueMonitor()
      resetQueueStatus()
      ElMessage.success(data.message || '已为您接入人工客服，请开始对话')
    } else {
      // 进入排队，启动位次轮询
      startQueueMonitor()
      ElMessage.info(data.message || '已进入人工排队，请耐心等待')
    }
  } catch (error) {
    const message = error?.message || '转人工失败，请稍后再试'
    ElMessage.warning(message)
  }
}
async function handleClose() {
  await endSession(session.value.sessionId)
  closedSession.value = session.value
  session.value.status = 'closed'
  stopQueueMonitor()
  resetQueueStatus()
  ws?.close()
  ElMessage.success('会话已结束')
}
async function restartSession() {
  // 结束当前 closed 会话的展示，强制创建全新 AI 会话（forceNew=true）
  session.value = null
  messages.value = []
  draft.value = ''
  closedSession.value = null
  stopQueueMonitor()
  resetQueueStatus()
  ws?.close()
  await start(true)
}
async function submitFeedback() { if (!feedback.satisfaction) return ElMessage.warning('请选择评分'); feedbackLoading.value = true; try { await feedbackApi.submitFeedback({ sessionId: closedSession.value.sessionId, satisfaction: feedback.satisfaction, comment: feedback.comment }); ElMessage.success('感谢您的评价') } finally { feedbackLoading.value = false } }
onMounted(() => { loadAiSummary(); start().catch(() => ElMessage.error('无法创建会话')) })
onUnmounted(() => {
  stopQueueMonitor()
  ws?.close()
  // 访客离开页面时若仍在排队，清理排队记录，避免客服工作台残留永远等不到的排队客户
  if (session.value
      && String(session.value.type || '').toLowerCase() === 'human'
      && String(session.value.status || '').toLowerCase() === 'waiting') {
    cancelQueue(session.value.sessionId).catch(() => {})
  }
})
</script>

<style scoped>
.customer-chat { max-width: 900px; margin: 0 auto; position: relative; }
.chat-card {
  margin-bottom: 16px;
  position: relative;
  overflow: hidden;
  background: rgba(255, 255, 255, .82) !important;
  border-color: rgba(255, 255, 255, .82);
  box-shadow: 0 14px 30px rgba(32, 71, 118, .10), inset 0 1px 0 rgba(255,255,255,.88) !important;
}
.chat-card::before {
  content: '';
  position: absolute;
  inset: 0 28% auto 0;
  height: 2px;
  background: linear-gradient(90deg, rgba(37,99,235,.62), rgba(8,145,178,.22), transparent);
}
.chat-header, .actions, .composer { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.chat-header { font-size: 15px; font-weight: 600; color: var(--app-text); }
/* 当前模型提示：弱化到辅助文字层级，不抢会话状态标签的视觉重心 */
.model-hint {
  font-size: 12px;
  font-weight: 400;
  color: var(--app-text-mute);
  max-width: 340px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.queue-alert { margin: 16px 0 0; }
.queue-status { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 16px; line-height: 1.5; }
/* 排队位次用警示色加粗突出，客户一眼能看到自己排第几 */
.queue-status strong { color: var(--app-warning); font-size: 16px; font-variant-numeric: tabular-nums; }
.queue-total { color: var(--app-text-mute); font-size: 12px; }
/* 预计等待时长：给客户一个明确的时间预期，避免干等 */
.queue-eta {
  color: var(--app-primary);
  font-size: 13px;
  font-weight: 600;
  background: var(--app-primary-soft);
  padding: 2px 8px;
  border-radius: 10px;
}

/* 消息滚动区：比卡片底色更深，形成内嵌的"对话画布" */
.message-box {
  height: 480px;
  overflow-y: auto;
  padding: 16px;
  background:
    radial-gradient(420px 240px at 78% 0%, rgba(8, 145, 178, .07), transparent 72%),
    var(--app-bg);
  border: 1px solid var(--app-border);
  border-radius: 8px;
  box-shadow: inset 0 1px 0 rgba(255,255,255,.75);
}
.message { max-width: 75%; margin: 12px 0; padding: 10px 14px; border-radius: 10px; line-height: 1.55; }
/* 本人消息：主色实底右对齐；对方消息（AI/人工）：白底描边左对齐 */
.mine {
  margin-left: auto;
  background: var(--app-primary);
  color: #fff;
  border: 1px solid var(--app-primary);
  border-top-right-radius: 2px;
  box-shadow: 0 1px 3px rgba(37, 99, 235, 0.24);
}
.theirs {
  background: var(--app-surface);
  color: var(--app-text);
  border: 1px solid var(--app-border);
  border-top-left-radius: 2px;
  box-shadow: var(--app-shadow-xs);
}
.message-sender { font-size: 12px; opacity: 0.72; margin-bottom: 4px; }
.message-content { white-space: pre-wrap; word-break: break-word; }
.message-content.recalled { color: var(--app-text-mute); font-style: italic; }
.message-actions { text-align: right; margin-top: 2px; }
/* 已读回执：客户自己的气泡是主色实底，未读用半透明白、已读用实白 + 对勾，避免与正文抢视线 */
.read-receipt {
  text-align: right;
  margin-top: 2px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.72);
  user-select: none;
}
.read-receipt.is-read { color: #fff; }
.read-receipt.is-read::before { content: '✓ '; }
.actions { justify-content: flex-end; padding: 12px 0; }.composer { display: flex; align-items: flex-end; gap: 12px; }.composer .el-input { flex: 1; }.composer-actions { display: flex; align-items: center; gap: 8px; flex-shrink: 0; }.feedback-card { display: grid; gap: 12px; }
/* 图片消息：限宽高，圆角，点击由 el-image 自带预览放大 */
.message-image { display: block; max-width: 240px; max-height: 240px; border-radius: 8px; cursor: zoom-in; background: var(--app-surface); }
</style>
