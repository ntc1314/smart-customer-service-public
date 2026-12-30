<template>
  <div class="ticket-detail">
    <el-card v-loading="loading" class="compact-card">
      <template #header>
        <div class="header">
          <span>工单 {{ order.orderNo }}</span>
          <div class="header-actions">
            <el-tag>{{ statusLabel(order.status) }}</el-tag>
            <el-button v-if="order.status !== 'CLOSED'" size="small" type="success" @click="close">确认关闭</el-button>
            <el-button v-if="order.status === 'CLOSED' || order.status === 'RESOLVED'" size="small" @click="reopen">处理结果不满意，重新打开</el-button>
          </div>
        </div>
      </template>

      <el-descriptions :column="1" border>
        <el-descriptions-item label="标题">{{ order.title || order.category || '—' }}</el-descriptions-item>
        <el-descriptions-item label="优先级">{{ order.priority }}</el-descriptions-item>
        <el-descriptions-item label="处理人">{{ handlerName || order.handler || '待分配' }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ order.createTime }}</el-descriptions-item>
        <el-descriptions-item label="问题描述">{{ order.description }}</el-descriptions-item>
      </el-descriptions>

      <h3 class="section-title">工单对话</h3>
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
              <span class="chat-role">{{ m.senderType === 'CUSTOMER' ? '我' : '客服' }}</span>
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

      <div v-if="order.status !== 'CLOSED'" class="reply-area">
        <el-input
          v-model="messageContent"
          type="textarea"
          :rows="2"
          placeholder="补充说明或追问...（按 Enter 发送）"
          @keydown.enter.prevent="sendMessage"
        />
        <div class="reply-actions">
          <el-button :icon="Picture" size="small" :loading="uploading" @click="triggerImagePicker" title="发送图片">图片</el-button>
          <input ref="imageInput" type="file" accept="image/*" style="display:none" @change="onImageSelected" />
          <span class="hint">按 Enter 发送</span>
          <el-button type="primary" size="small" :loading="msgLoading" @click="sendMessage">留言</el-button>
        </div>
      </div>

      <h3 class="section-title">处理进度</h3>
      <el-timeline>
        <el-timeline-item v-for="log in logs" :key="log.id" :timestamp="log.createTime">{{ log.remark || log.action }}</el-timeline-item>
      </el-timeline>

      <div v-if="order.status === 'CLOSED' || order.status === 'RESOLVED'" class="feedback">
        <h3>服务评价</h3>
        <el-rate v-model="feedback.satisfaction" />
        <el-input v-model="feedback.comment" type="textarea" :rows="3" placeholder="请输入评价内容（选填）" />
        <el-button type="primary" size="small" :loading="feedbackLoading" @click="submitFeedback">提交评价</el-button>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getUserById } from '@/api/auth'
import { feedbackApi } from '@/api/feedback'
import { closeWorkorder, getWorkOrderDetail, getWorkOrderLogs, getWorkOrderMessages, postWorkOrderMessage, reopenWorkorder } from '@/api/workorder'
import { uploadChatImage } from '@/api/chat'
import { Picture } from '@element-plus/icons-vue'

const route = useRoute()
const loading = ref(true)
const feedbackLoading = ref(false)
const msgLoading = ref(false)
const order = reactive({})
const logs = ref([])
const messages = ref([])
const feedback = reactive({ satisfaction: 0, comment: '' })
const messageContent = ref('')
const handlerName = ref('')
const chatScroll = ref(null)
const imageInput = ref(null)
const uploading = ref(false)

const statusLabel = value => ({
  PENDING: '待处理',
  PROCESSING: '处理中',
  TRANSFERRED: '已转派',
  RESOLVED: '已解决',
  CLOSED: '已关闭'
}[String(value || '').toUpperCase()] || value || '-')

async function loadHandlerName() {
  const id = order.handler || order.assignedTo
  if (!id) return
  try {
    const res = await getUserById(id)
    if (res.data && res.data.username) {
      handlerName.value = res.data.username
    }
  } catch (e) {
    handlerName.value = ''
  }
}

async function scrollToBottom() {
  await nextTick()
  if (chatScroll.value) {
    chatScroll.value.scrollTop = chatScroll.value.scrollHeight
  }
}

watch(messages, scrollToBottom, { flush: 'post' })

async function load() {
  try {
    const [detail, logResult, msgResult] = await Promise.all([
      getWorkOrderDetail(route.params.id),
      getWorkOrderLogs(route.params.id),
      getWorkOrderMessages(route.params.id)
    ])
    Object.assign(order, detail.data)
    logs.value = logResult.data || []
    messages.value = msgResult || []
    await loadHandlerName()
    await scrollToBottom()
  } catch {
    ElMessage.error('工单详情加载失败')
  } finally {
    loading.value = false
  }
}

async function sendMessage() {
  if (!messageContent.value.trim()) return ElMessage.warning('请输入内容')
  msgLoading.value = true
  try {
    await postWorkOrderMessage(route.params.id, {
      content: messageContent.value.trim(),
      senderName: order.customerName
    })
    messageContent.value = ''
    messages.value = await getWorkOrderMessages(route.params.id)
    ElMessage.success('留言成功')
  } catch (e) {
    ElMessage.error(e.message || '留言失败')
  } finally {
    msgLoading.value = false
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
    await postWorkOrderMessage(route.params.id, {
      content: url,
      contentType: 'IMAGE',
      mediaUrl: url,
      senderName: order.customerName
    })
    messages.value = await getWorkOrderMessages(route.params.id)
    ElMessage.success('图片已发送')
  } catch (err) {
    ElMessage.error(err.message || '图片发送失败')
  } finally {
    uploading.value = false
  }
}

async function reopen() {
  try {
    await reopenWorkorder(route.params.id, { reason: '客户对处理结果不满意' })
    ElMessage.success('工单已重新打开')
    await load()
  } catch {
    // request interceptor shows the reason
  }
}

async function close() {
  try {
    await ElMessageBox.confirm('确认关闭这张工单吗？关闭后仍可在需要时重新打开。', '确认关闭', {
      type: 'warning',
      confirmButtonText: '确认关闭',
      cancelButtonText: '取消'
    })
    const user = JSON.parse(localStorage.getItem('userInfo') || '{}')
    await closeWorkorder(route.params.id, {
      operator: user.username || user.userId || user.id,
      remark: '客户确认关闭工单'
    })
    ElMessage.success('工单已关闭')
    await load()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(error.message || '关闭工单失败')
    }
  }
}

async function submitFeedback() {
  if (!feedback.satisfaction) return ElMessage.warning('请选择评分')
  feedbackLoading.value = true
  try {
    if (!order.relatedChatId) return ElMessage.warning('该工单没有关联会话')
    await feedbackApi.submitFeedback({
      sessionId: order.relatedChatId,
      satisfaction: feedback.satisfaction,
      comment: feedback.comment
    })
    ElMessage.success('评价提交成功')
  } finally {
    feedbackLoading.value = false
  }
}

let pollTimer = null
onMounted(() => {
  load()
  pollTimer = setInterval(() => {
    if (route.params.id) {
      getWorkOrderMessages(route.params.id)
        .then(res => { messages.value = res || [] })
        .catch(() => {})
    }
  }, 500)
})
onUnmounted(() => {
  if (pollTimer) clearInterval(pollTimer)
})
</script>

<style scoped>
.ticket-detail {
  max-width: 1180px;
  margin: auto;
}

.header,
.header-actions {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

:deep(.el-card__header) {
  padding: 10px 14px;
}

:deep(.el-card__body) {
  padding: 14px;
}

.section-title {
  margin-top: 16px;
  margin-bottom: 8px;
  font-size: 16px;
  font-weight: 600;
}

.feedback {
  display: grid;
  gap: 12px;
  margin-top: 12px;
}

.reply-area {
  margin-top: 12px;
}

.reply-actions {
  margin-top: 8px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.hint {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}

.chat-scroll {
  max-height: 320px;
  overflow-y: auto;
  margin: 0 -14px;
  padding: 0 14px;
}

.chat-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 8px 0;
}

.chat-bubble-wrap {
  display: flex;
  flex-direction: column;
  max-width: 80%;
}

.chat-bubble-wrap.customer {
  align-self: flex-end;
  align-items: flex-end;
}

.chat-bubble-wrap.staff {
  align-self: flex-start;
  align-items: flex-start;
}

.chat-meta {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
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
  background: var(--el-color-primary-light-9);
  border-bottom-right-radius: 4px;
}

.staff .chat-bubble {
  background: var(--el-color-info-light-9);
  border-bottom-left-radius: 4px;
}

.chat-sender {
  display: block;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
  margin-bottom: 2px;
}

.chat-content {
  margin: 0;
  color: var(--el-text-color-primary);
}

.chat-image {
  max-width: 240px;
  max-height: 240px;
  border-radius: 8px;
  cursor: zoom-in;
  display: block;
}
</style>
