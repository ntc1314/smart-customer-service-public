<template>
  <div class="page-container">
    <!-- 搜索栏 -->
    <el-card class="search-card">
      <div class="search-bar">
        <el-input
          v-model="searchForm.keyword"
          placeholder="搜索客户姓名"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="searchForm.staffId" placeholder="客服" clearable style="width: 140px">
          <el-option v-for="s in staffOptions" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
        <el-date-picker
          v-model="searchForm.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 260px"
        />
        <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>
    </el-card>

    <!-- 对话列表 -->
    <el-card>
      <el-table :data="tableData" stripe v-loading="loading" style="width: 100%">
        <el-table-column label="会话ID" width="160">
          <template #default="{ row }">
            <el-tooltip :content="row.sessionId" placement="top">
              <span class="short-id">{{ shortId(row.sessionId) }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="customerName" label="客户" width="120" />
        <el-table-column prop="staffName" label="客服" width="120" />
        <el-table-column prop="messageCount" label="消息数" width="80" />
        <el-table-column prop="summary" label="对话摘要" min-width="250" show-overflow-tooltip />
        <el-table-column prop="source" label="来源" width="100">
          <template #default="{ row }">
            <el-tag :type="row.source === 'AI_TRANSFER' ? 'warning' : 'info'" size="small">
              {{ row.source === 'AI_TRANSFER' ? 'AI转人工' : '直接接入' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="satisfaction" label="满意度" width="100">
          <template #default="{ row }">
            <span v-if="row.satisfaction">{{ row.satisfaction }}/5</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="startTime" label="开始时间" width="180" />
        <el-table-column prop="endTime" label="结束时间" width="180" />
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="viewDetail(row)">查看</el-button>
            <el-button type="danger" link size="small" @click="removeHistory(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper">
        <el-pagination
          v-model:current-page="pagination.page"
          v-model:page-size="pagination.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="pagination.total"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="loadData"
          @current-change="loadData"
        />
      </div>
    </el-card>

    <!-- 对话详情对话框 -->
    <el-dialog v-model="detailVisible" title="对话详情" width="700px" destroy-on-close>
      <div class="detail-header">
        <el-descriptions :column="3" size="small" border>
          <el-descriptions-item label="客户">{{ detailData.customerName }}</el-descriptions-item>
          <el-descriptions-item label="客服">{{ detailData.staffName }}</el-descriptions-item>
          <el-descriptions-item label="满意度">{{ detailData.satisfaction || '-' }}</el-descriptions-item>
        </el-descriptions>
      </div>

      <div class="detail-messages">
        <div v-for="msg in detailMessages" :key="msg.id" :class="['detail-msg-row', messageRowClass(msg)]">
          <div :class="['message-bubble', messageSender(msg) === 'staff' ? 'staff' : messageSender(msg) === 'ai' ? 'ai' : 'customer']">
            <div class="message-sender">
              {{ senderLabel(messageSender(msg)) }}
            </div>
            <el-tag v-if="messageSender(msg) === 'ai' && msg.source && sourceLabel(msg.source)" size="small" type="info">{{ sourceLabel(msg.source) }}</el-tag>
            <div class="message-content">
              <el-image v-if="isImageMessage(msg)" :src="imageSrc(msg)" :preview-src-list="[imageSrc(msg)]" fit="cover" class="message-image" />
              <span v-else>{{ msg.content }}</span>
            </div>
            <div class="message-time">{{ formatTime(msg.timestamp) }}</div>
          </div>
        </div>
        <el-empty v-if="detailMessages.length === 0" description="暂无消息记录" :image-size="70" />
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { Search, Refresh } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { deleteSession, getChatHistory, getSessionMessages } from '@/api/chat'
import { getStaffList } from '@/api/staff'

const loading = ref(false)
const detailVisible = ref(false)

const searchForm = reactive({ keyword: '', staffId: '', dateRange: [] })
const pagination = reactive({ page: 1, pageSize: 10, total: 0 })
const tableData = ref([])
const detailData = ref({})
const detailMessages = ref([])

const staffOptions = ref([])

function shortId(value) {
  const text = String(value ?? '')
  return text.length > 12 ? `...${text.slice(-8)}` : text
}

function formatTime(timestamp) {
  if (!timestamp) return ''
  const d = new Date(timestamp)
  if (Number.isNaN(d.getTime())) return String(timestamp)
  const now = new Date()
  const time = `${d.getHours().toString().padStart(2, '0')}:${d.getMinutes().toString().padStart(2, '0')}`
  return d.toDateString() === now.toDateString()
    ? time
    : `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${time}`
}

function senderLabel(sender) {
  return sender === 'staff' ? '客服' : sender === 'ai' ? 'AI 助手' : '客户'
}

function sourceLabel(source) {
  // 后端 source 共 6 种：LLM / HYBRID / TFIDF / META / NONE / I5。
  // HYBRID 是 I3 混合检索主通道（TF-IDF 召回 + LLM Rerank + LLM 生成），最终仍由大模型作答，不能算兜底。
  const labels = {
    LLM: '大模型回答',
    HYBRID: '大模型回答',
    TFIDF: '知识库降级回答',
    META: '身份说明',
    NONE: '系统提示',
    I5: '转人工提示'
  }
  return labels[source] || '兜底回答'
}

function messageSender(message) {
  return String(message?.sender || message?.senderType || '').toLowerCase()
}

function messageRowClass(message) {
  return messageSender(message) === 'staff' ? 'detail-msg-row--staff' : 'detail-msg-row--left'
}

// 是否为图片消息
function isImageMessage(message) {
  if (!message) return false
  if (message.contentType === 'IMAGE') return true
  return !message.content && !!message.mediaUrl
}
// 图片访问 URL
function imageSrc(message) {
  return message.content || message.mediaUrl
}

async function loadData() {
  loading.value = true
  try {
    const res = await getChatHistory({
      page: pagination.page,
      pageSize: pagination.pageSize,
      ...searchForm
    })
    tableData.value = res.data?.records || res.data || []
    pagination.total = res.data?.total || 0
  } catch (e) {
    tableData.value = []
    pagination.total = 0
    ElMessage.error('获取会话历史失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pagination.page = 1
  loadData()
}

function handleReset() {
  searchForm.keyword = ''
  searchForm.staffId = ''
  searchForm.dateRange = []
  handleSearch()
}

async function viewDetail(row) {
  detailData.value = row
  try {
    const res = await getSessionMessages(row.sessionId)
    detailMessages.value = res.data || []
  } catch (e) {
    detailMessages.value = []
    ElMessage.error('获取会话消息失败')
  }
  detailVisible.value = true
}

async function removeHistory(row) {
  try {
    await ElMessageBox.confirm('删除后会同时删除该会话的全部消息，确定继续吗？', '删除历史对话', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
    await deleteSession(row.sessionId)
    if (detailData.value.sessionId === row.sessionId) detailVisible.value = false
    ElMessage.success('历史对话已删除')
    await loadData()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '删除历史对话失败')
  }
}

onMounted(async () => {
  await Promise.allSettled([
    loadData(),
    getStaffList({ page: 1, pageSize: 200 }).then(res => { staffOptions.value = res.data?.records || [] })
  ])
})
</script>

<style scoped>
.search-card {
  margin-bottom: 16px;
}

.search-card :deep(.el-card__body) {
  padding: 16px 20px;
}

.detail-header {
  margin-bottom: 20px;
}

.detail-messages {
  max-height: 500px;
  overflow-y: auto;
  padding: 16px;
  background: #f9f9f9;
  border-radius: 8px;
}

.detail-msg-row {
  display: flex;
  margin-bottom: 12px;
}

.detail-msg-row--left {
  justify-content: flex-start;
}

.detail-msg-row--staff {
  justify-content: flex-end;
}

.detail-msg-row .message-bubble {
  max-width: 70%;
  padding: 10px 14px;
  border-radius: 12px;
  word-break: break-word;
  line-height: 1.5;
}

/* 历史消息气泡：与工作台保持同一套角色配色，
   客户白底描边 / 客服主色实底 / AI 淡青底 */
.detail-msg-row .message-bubble.customer {
  background: var(--app-surface);
  color: var(--app-text);
  border: 1px solid var(--app-border);
  border-top-left-radius: 2px;
  box-shadow: var(--app-shadow-xs);
}

.detail-msg-row .message-bubble.staff {
  background: var(--app-primary);
  color: #fff;
  border: 1px solid var(--app-primary);
  border-top-right-radius: 2px;
  box-shadow: 0 1px 3px rgba(37, 99, 235, 0.24);
}

.detail-msg-row .message-bubble.ai {
  background: var(--app-info-soft);
  color: var(--app-text);
  border: 1px solid rgba(8, 145, 178, 0.24);
  border-top-left-radius: 2px;
}

.detail-msg-row .message-sender {
  font-size: 12px;
  opacity: 0.7;
  margin-bottom: 4px;
}

.detail-msg-row .message-content {
  font-size: 14px;
}

.detail-msg-row .message-image {
  display: block;
  max-width: 240px;
  max-height: 240px;
  border-radius: 8px;
  cursor: zoom-in;
  background: var(--app-surface);
}

.detail-msg-row .message-time {
  font-size: 11px;
  opacity: 0.5;
  margin-top: 4px;
  text-align: right;
}

.detail-msg-row--left .message-time {
  text-align: left;
}

.short-id {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>





