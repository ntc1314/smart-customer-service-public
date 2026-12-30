<template>
  <div class="page-container">
    <el-page-header @back="goBack" class="page-header">
      <template #content>
        <span class="page-title">工单详情 - {{ orderData.id }}</span>
      </template>
    </el-page-header>

    <el-row :gutter="16" class="main-row">
      <!-- 左侧：工单信息 + 工单对话 + 处理记录 -->
      <el-col :span="16">
        <el-card class="compact-card">
          <template #header>
            <div class="card-header">
              <span class="card-title">工单信息</span>
              <el-tag :type="statusMap[orderData.status]?.type" size="default">
                {{ statusMap[orderData.status]?.label }}
              </el-tag>
            </div>
          </template>

          <el-descriptions :column="2" border>
            <el-descriptions-item label="工单号">{{ orderData.id }}</el-descriptions-item>
            <el-descriptions-item label="优先级">
              <el-tag :type="priorityMap[orderData.priority]?.type" size="small">
                {{ priorityMap[orderData.priority]?.label }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="客户姓名">{{ orderData.customerName }}</el-descriptions-item>
            <el-descriptions-item label="处理人">{{ handlerName || orderData.handler || '未分配' }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ orderData.createTime }}</el-descriptions-item>
            <el-descriptions-item label="更新时间">{{ orderData.updateTime }}</el-descriptions-item>
            <el-descriptions-item label="标题" :span="2">{{ orderData.title || orderData.description || '—' }}</el-descriptions-item>
            <el-descriptions-item label="SLA 剩余">
              <el-tag v-if="isSlaFinished" type="info" size="small">已结束</el-tag>
              <el-tag v-else :type="slaTagType" size="small" effect="dark">{{ slaText }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="解决截止">{{ orderData.resolveDeadline || '—' }}</el-descriptions-item>
            <el-descriptions-item v-if="orderData.escalated === 1" label="超时升级" :span="2">
              <el-tag type="danger" size="small">已超时并通知管理员</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="问题描述" :span="2">{{ orderData.description }}</el-descriptions-item>
          </el-descriptions>

          <!-- 操作区域（仅客服/管理员） -->
          <div class="action-area" v-if="!isCustomer">
            <el-button v-if="orderData.status === 'RESOLVED' || orderData.status === 'CLOSED'" type="warning" @click="reopenVisible = true">重开工单</el-button>
            <el-button v-if="orderData.status === 'PENDING' || orderData.status === 'PROCESSING' || orderData.status === 'TRANSFERRED'" type="primary" plain @click="transferVisible = true">转派</el-button>
            <el-button
              v-if="orderData.status === 'PENDING'"
              type="primary"
              :loading="claiming"
              @click="handleClaim"
            >
              领取工单
            </el-button>
            <el-button
              v-if="orderData.status === 'PROCESSING'"
              type="success"
              @click="handleStatusChange('RESOLVED')"
            >
              标记解决
            </el-button>
            <el-button type="info" @click="handleStatusChange('CLOSED')">关闭工单</el-button>
          </div>
        </el-card>

        <!-- 工单对话：对客可见回复 + 客户留言会话线程 -->
        <el-card class="compact-card chat-card">
          <template #header>
            <span class="card-title">工单对话</span>
          </template>
          <div ref="chatScroll" class="chat-scroll">
            <el-empty v-if="messages.length === 0" description="暂无对话" :image-size="60" />
            <div v-else class="chat-list">
              <div
                v-for="m in messages"
                :key="m.id"
                class="chat-bubble-wrap"
                :class="m.senderType === 'CUSTOMER' ? 'customer' : 'staff'"
              >
                <div class="chat-meta">
                  <span class="chat-role">{{ m.senderType === 'CUSTOMER' ? '客户' : '客服' }}</span>
                  <el-tag v-if="m.isInternal === 1" size="small" type="info">内部备注</el-tag>
                  <span class="chat-time">{{ m.createTime }}</span>
                </div>
                <div class="chat-bubble">
                  <span v-if="m.senderName" class="chat-sender">{{ m.senderName }}</span>
                  <el-image
                    v-if="isImageMessage(m)"
                    :src="imageSrc(m)"
                    :preview-src-list="[imageSrc(m)]"
                    fit="cover"
                    class="chat-image"
                    preview-teleported
                  />
                  <p v-else-if="m.content" class="chat-content">{{ m.content }}</p>
                </div>
              </div>
            </div>
          </div>

          <div class="reply-area" v-if="orderData.status !== 'CLOSED'">
            <el-input
              v-model="replyContent"
              type="textarea"
              :rows="2"
              :placeholder="replyInternal ? '内部备注（仅客服可见），按 Enter 保存...' : '输入对客户的回复，按 Enter 发送...'"
              @keydown.enter.prevent="handleSendMessage"
            />
            <div class="reply-actions">
              <el-button :icon="Picture" size="small" :loading="uploading" @click="triggerImagePicker" title="发送图片">图片</el-button>
              <input ref="imageInput" type="file" accept="image/*" style="display:none" @change="onImageSelected" />
              <el-checkbox v-model="replyInternal" size="small">内部备注（仅客服可见）</el-checkbox>
              <el-button type="primary" size="small" :loading="submitLoading" @click="handleSendMessage">发送</el-button>
            </div>
          </div>
        </el-card>

        <!-- 处理记录 -->
        <el-card class="compact-card">
          <template #header><span class="card-title">处理记录</span></template>
          <el-timeline>
            <el-timeline-item
              v-for="(log, index) in processLogs"
              :key="index"
              :timestamp="log.time"
              placement="top"
              :type="log.type"
            >
              <div class="timeline-content">
                <span class="timeline-user">{{ log.operator }}</span>
                <span class="timeline-action">{{ log.action }}</span>
                <p v-if="log.content" class="timeline-detail">{{ log.content }}</p>
              </div>
            </el-timeline-item>
          </el-timeline>
        </el-card>
      </el-col>

      <!-- 右侧客户信息 -->
      <el-col :span="8">
        <el-card class="compact-card">
          <template #header><span class="card-title">客户信息</span></template>
          <el-descriptions :column="1" size="default">
            <el-descriptions-item label="姓名">{{ orderData.customerName }}</el-descriptions-item>
            <el-descriptions-item label="手机">{{ orderData.customerPhone }}</el-descriptions-item>
            <el-descriptions-item label="邮箱">{{ orderData.customerEmail }}</el-descriptions-item>
            <el-descriptions-item label="VIP等级">
              <el-tag type="warning" size="small">{{ orderData.customerLevel || '普通' }}</el-tag>
            </el-descriptions-item>
          </el-descriptions>
        </el-card>

        <el-card class="compact-card">
          <template #header><span class="card-title">关联对话</span></template>
          <div class="related-chats">
            <div v-if="orderData.relatedChatId" class="related-session">会话：{{ orderData.relatedChatId }}</div>
            <div v-for="chat in relatedChats" :key="chat.id" class="chat-item">
              <el-icon><ChatDotRound /></el-icon>
              <span class="chat-summary">{{ chat.summary }}</span>
              <span class="chat-time">{{ chat.time }}</span>
            </div>
            <el-empty v-if="relatedChats.length === 0" description="暂无关联对话" :image-size="60" />
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>

  <!-- 重开工单对话框 -->
  <el-dialog v-model="reopenVisible" title="重开工单" width="420px">
    <el-input v-model="reopenReason" type="textarea" placeholder="请输入重开原因" />
    <template #footer>
      <el-button @click="reopenVisible = false">取消</el-button>
      <el-button type="primary" @click="handleReopen">确认重开</el-button>
    </template>
  </el-dialog>

  <!-- 转派工单对话框 -->
  <el-dialog v-model="transferVisible" title="转派工单" width="420px">
    <el-input v-model="transferHandler" placeholder="请输入处理人用户ID" />
    <el-input v-model="transferReason" type="textarea" placeholder="请输入转派原因" style="margin-top: 12px" />
    <template #footer>
      <el-button @click="transferVisible = false">取消</el-button>
      <el-button type="primary" @click="handleTransfer">确认转派</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted, nextTick, watch, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChatDotRound, Picture } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { getWorkOrderDetail, updateWorkOrderStatus, reopenWorkorder, transferWorkorder, getWorkOrderLogs, getWorkOrderMessages, postWorkOrderMessage, claimWorkOrder } from '@/api/workorder'
import { getSessionMessages, uploadChatImage } from '@/api/chat'
import { getUserById } from '@/api/auth'

const route = useRoute()
const router = useRouter()
const submitLoading = ref(false)
const replyContent = ref('')
const handlerName = ref('')
const reopenVisible = ref(false)
const reopenReason = ref('')
const transferVisible = ref(false)
const transferHandler = ref('')
const transferReason = ref('')
const claiming = ref(false)
const operator = JSON.parse(localStorage.getItem('userInfo') || '{}').username || 'current-user'
const role = (JSON.parse(localStorage.getItem('userInfo') || '{}').role || '').toUpperCase()
const isCustomer = role === 'CUSTOMER'
const messages = ref([])
const replyInternal = ref(false)
const imageInput = ref(null)
const uploading = ref(false)
let pollTimer = null
const chatScroll = ref(null)

const statusMap = {
  PENDING: { label: '待处理', type: 'warning' },
  PROCESSING: { label: '处理中', type: 'primary' },
  RESOLVED: { label: '已解决', type: 'success' },
  CLOSED: { label: '已关闭', type: 'info' },
  TRANSFERRED: { label: '已转派', type: 'primary' }
}
const priorityMap = {
  HIGH: { label: '高', type: 'danger' },
  MEDIUM: { label: '中', type: 'warning' },
  LOW: { label: '低', type: 'success' }
}
const orderData = reactive({
  id: '', title: '', description: '', status: '', priority: '',
  customerName: '', customerPhone: '', customerEmail: '', customerLevel: '',
  handler: '', createTime: '', updateTime: '', relatedChatId: ''
})
const processLogs = ref([])
const relatedChats = ref([])

/* ===== SLA 倒计时（V28）===== */
const SLA_FINISHED = ['resolved', 'closed']
const isSlaFinished = computed(() => SLA_FINISHED.includes(String(orderData.status || '').toLowerCase()))
const slaText = computed(() => {
  if (!orderData.resolveDeadline) return '未设置'
  const ms = new Date(orderData.resolveDeadline).getTime() - Date.now()
  if (Number.isNaN(ms)) return '未设置'
  const minutes = Math.floor(Math.abs(ms) / 60000)
  const readable = minutes < 60
    ? `${minutes} 分钟`
    : minutes < 1440
      ? `${Math.floor(minutes / 60)} 小时`
      : `${Math.floor(minutes / 1440)} 天`
  return ms >= 0 ? `剩 ${readable}` : `超时 ${readable}`
})
const slaTagType = computed(() => {
  if (!orderData.resolveDeadline) return 'info'
  const ms = new Date(orderData.resolveDeadline).getTime() - Date.now()
  if (Number.isNaN(ms)) return 'info'
  if (ms < 0) return 'danger'
  return String(orderData.slaStatus || '').toLowerCase() === 'warning' ? 'warning' : 'success'
})

async function loadData() {
  const res = await getWorkOrderDetail(route.params.id)
  if (!res.data) throw new Error('工单详情为空')
  Object.assign(orderData, res.data)
  if (orderData.handler) {
    try {
      const userRes = await getUserById(orderData.handler)
      if (userRes.data && userRes.data.username) handlerName.value = userRes.data.username
    } catch (e) { /* 降级显示ID */ }
  }
  const logs = await getWorkOrderLogs(route.params.id)
  processLogs.value = (logs.data || []).map(log => ({
    time: log.createTime,
    operator: log.operator || '系统',
    action: log.action,
    content: log.remark,
    type: 'primary'
  }))
  try { messages.value = await getWorkOrderMessages(route.params.id) } catch (e) { messages.value = [] }
  relatedChats.value = []
  if (orderData.relatedChatId) {
    try {
      const sessionMessages = await getSessionMessages(orderData.relatedChatId)
      relatedChats.value = (sessionMessages.data || []).map(message => ({
        id: message.id || `${message.timestamp}-${message.sender}`,
        summary: `${message.sender === 'customer' ? '客户' : message.sender === 'staff' ? '客服' : 'AI'}：${message.content || ''}`,
        time: message.timestamp || ''
      })).slice(-8)
    } catch (error) {
      ElMessage.warning('关联会话暂时无法加载')
    }
  }
  await scrollToBottom()
}

function goBack() { router.push('/workorder/list') }

async function handleReopen() {
  if (!reopenReason.value.trim()) {
    ElMessage.warning('请输入重开原因')
    return
  }
  try {
    await reopenWorkorder(orderData.id, { operator, reason: reopenReason.value.trim() })
    reopenVisible.value = false
    reopenReason.value = ''
    await loadData()
    ElMessage.success('工单已重开')
  } catch (e) {
    ElMessage.error(e.message || '重开失败')
  }
}

async function handleTransfer() {
  if (!transferHandler.value.trim()) {
    ElMessage.warning('请输入处理人')
    return
  }
  try {
    await transferWorkorder(orderData.id, {
      handlerId: transferHandler.value.trim(),
      transferReason: transferReason.value.trim(),
      operator
    })
    transferVisible.value = false
    await loadData()
    ElMessage.success('工单转派成功')
  } catch (e) {
    ElMessage.error(e.message || '转派失败')
  }
}

async function handleClaim() {
  if (claiming.value) return
  claiming.value = true
  try {
    await claimWorkOrder(orderData.id, operator)
    await loadData()
    ElMessage.success('已领取工单，请开始处理')
  } catch (e) {
    ElMessage.error(e.message || '领取失败')
  } finally {
    claiming.value = false
  }
}

async function handleStatusChange(status) {
  try {
    await updateWorkOrderStatus(orderData.id, status, operator)
    await loadData()
    ElMessage.success('状态已更新')
  } catch (e) {
    ElMessage.error(e.message || '状态更新失败')
  }
}

async function loadMessages() {
  try {
    messages.value = await getWorkOrderMessages(orderData.id)
    await scrollToBottom()
  } catch (e) {
    messages.value = []
  }
}

async function handleSendMessage() {
  if (!replyContent.value.trim()) {
    ElMessage.warning('请输入内容')
    return
  }
  submitLoading.value = true
  try {
    await postWorkOrderMessage(orderData.id, {
      content: replyContent.value.trim(),
      internal: replyInternal.value,
      senderName: operator
    })
    replyContent.value = ''
    replyInternal.value = false
    await loadMessages()
    ElMessage.success('发送成功')
  } catch (e) {
    ElMessage.error(e.message || '发送失败')
  } finally {
    submitLoading.value = false
  }
}

function isImageMessage(m) {
  return m?.contentType === 'IMAGE' || (!!m?.mediaUrl && m?.contentType !== 'TEXT')
}

function imageSrc(m) {
  return m?.mediaUrl || m?.content || ''
}

function triggerImagePicker() {
  imageInput.value?.click()
}

async function onImageSelected(e) {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (!file) return
  uploading.value = true
  try {
    const res = await uploadChatImage(file)
    const url = res.data?.url || res.data
    if (!url) throw new Error('上传失败，未返回图片地址')
    await postWorkOrderMessage(orderData.id, {
      content: url,
      contentType: 'IMAGE',
      mediaUrl: url,
      internal: replyInternal.value,
      senderName: operator
    })
    await loadMessages()
    ElMessage.success('图片已发送')
  } catch (err) {
    ElMessage.error(err.message || '图片发送失败')
  } finally {
    uploading.value = false
  }
}

async function scrollToBottom() {
  await nextTick()
  if (chatScroll.value) {
    chatScroll.value.scrollTop = chatScroll.value.scrollHeight
  }
}

watch(messages, scrollToBottom, { flush: 'post' })

onMounted(() => {
  loadData().catch(e => ElMessage.error(e.message || '工单详情加载失败'))
  pollTimer = setInterval(() => {
    if (orderData.id) loadMessages()
  }, 500)
})

onUnmounted(() => {
  if (pollTimer) clearInterval(pollTimer)
})
</script>

<style scoped>
.page-header {
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  padding: 12px 16px;
  border-radius: var(--app-radius);
  box-shadow: var(--app-shadow-sm);
}

.page-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--app-text);
}

.main-row {
  margin-top: 12px;
}

:deep(.el-card__header) {
  padding: 10px 14px;
}

:deep(.el-card__body) {
  padding: 14px;
}

.compact-card {
  margin-bottom: 12px;
}

.compact-card:last-child {
  margin-bottom: 0;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--app-text);
}

.action-area {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid var(--app-border);
}

.chat-card :deep(.el-card__body) {
  display: flex;
  flex-direction: column;
  padding: 0;
}

.chat-scroll {
  max-height: 420px;
  overflow-y: auto;
  padding: 14px;
}

.reply-area {
  padding: 12px 14px;
  border-top: 1px solid var(--app-border);
  background: var(--app-surface);
}

.reply-actions {
  margin-top: 8px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.timeline-content {
  line-height: 1.6;
}

.timeline-user {
  font-weight: 600;
  color: var(--app-text);
}

.timeline-action {
  color: var(--app-text-sub);
  margin-left: 8px;
}

.timeline-detail {
  margin-top: 4px;
  color: var(--app-text-mute);
  font-size: 13px;
}

.related-chats .chat-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 0;
  border-bottom: 1px solid var(--app-border);
}

.related-session {
  color: var(--app-text-sub);
  font-size: 12px;
  margin-bottom: 6px;
  word-break: break-all;
}

.chat-item:last-child {
  border-bottom: none;
}

.chat-summary {
  flex: 1;
  font-size: 13px;
  color: var(--app-text-sub);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat-time {
  font-size: 12px;
  color: var(--app-text-mute);
  flex-shrink: 0;
}

.chat-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.chat-bubble-wrap {
  display: flex;
  flex-direction: column;
  max-width: 80%;
}

.chat-bubble-wrap.customer {
  align-self: flex-start;
  align-items: flex-start;
}

.chat-bubble-wrap.staff {
  align-self: flex-end;
  align-items: flex-end;
}

.chat-meta {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 2px;
  font-size: 12px;
  color: var(--app-text-sub);
}

.chat-role {
  font-weight: 600;
  color: var(--el-color-primary);
}

.chat-bubble {
  padding: 8px 12px;
  border-radius: 12px;
  line-height: 1.5;
  word-break: break-word;
}

.customer .chat-bubble {
  background: var(--el-color-info-light-9);
  border-bottom-left-radius: 4px;
}

.staff .chat-bubble {
  background: var(--el-color-primary-light-9);
  border-bottom-right-radius: 4px;
}

.chat-sender {
  display: block;
  font-size: 12px;
  font-weight: 600;
  color: var(--app-text-sub);
  margin-bottom: 2px;
}

.chat-content {
  margin: 0;
  color: var(--app-text);
}

.chat-image {
  max-width: 240px;
  max-height: 240px;
  border-radius: 8px;
  cursor: zoom-in;
  display: block;
}
</style>
