<template>
  <div class="page-container">
    <el-card class="search-card">
      <div class="search-bar">
        <el-select v-model="filters.reviewStatus" placeholder="复核状态" clearable style="width:140px" @change="reload">
          <el-option value="pending" label="待复核" />
          <el-option value="reviewed" label="已复核" />
        </el-select>
        <el-select v-model="filters.grade" placeholder="等级" clearable style="width:140px" @change="reload">
          <el-option value="excellent" label="优秀（≥90）" />
          <el-option value="good" label="良好（80-89）" />
          <el-option value="pass" label="合格（60-79）" />
          <el-option value="fail" label="不合格（<60）" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="flex-spacer" />
        <el-button :loading="analyzing" @click="handleAnalyzeRecent">批量质检最近会话</el-button>
      </div>
    </el-card>

    <el-card>
      <el-table :data="rows" v-loading="loading" stripe style="width:100%">
        <el-table-column prop="sessionId" label="会话ID" width="180" show-overflow-tooltip />
        <el-table-column prop="staffName" label="客服" width="110">
          <template #default="{ row }">{{ row.staffName || '-' }}</template>
        </el-table-column>
        <el-table-column label="质检总分" width="120">
          <template #default="{ row }">
            <el-tag :type="scoreTagType(row.totalScore)" size="small" effect="dark">{{ row.totalScore }} 分</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="等级" width="100">
          <template #default="{ row }">
            <span :class="['grade-text', row.grade]">{{ gradeLabel(row.grade) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="问题项" width="90">
          <template #default="{ row }">
            <el-tag v-if="row.issueCount > 0" type="warning" size="small">{{ row.issueCount }} 项</el-tag>
            <el-tag v-else type="success" size="small">无</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="客户满意度" width="110">
          <template #default="{ row }">
            <span v-if="row.satisfaction">{{ row.satisfaction }} 星</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="复核状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.reviewStatus === 'reviewed' ? 'success' : 'warning'" size="small">
              {{ row.reviewStatus === 'reviewed' ? '已复核' : '待复核' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="质检时间" width="170" />
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openCard(row)">评分卡</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!loading && rows.length===0" description="暂无质检记录，可点击「批量质检最近会话」生成" />
      <el-pagination
        v-model:current-page="pagination.page"
        v-model:page-size="pagination.pageSize"
        :page-sizes="[10, 20, 50]"
        :total="pagination.total"
        layout="total, sizes, prev, pager, next"
        style="margin-top:16px"
        @size-change="load"
        @current-change="load"
      />
    </el-card>

    <!-- 评分卡抽屉：问题项可定位到消息 -->
    <el-drawer v-model="cardVisible" title="服务评分卡" size="640px" destroy-on-close append-to-body>
      <div v-if="current" v-loading="cardLoading">
        <el-descriptions :column="2" border size="small" style="margin-bottom:14px">
          <el-descriptions-item label="会话ID">{{ current.sessionId }}</el-descriptions-item>
          <el-descriptions-item label="客服">{{ current.staffName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="质检总分">
            <el-tag :type="scoreTagType(current.totalScore)" size="small" effect="dark">{{ current.totalScore }} 分</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="等级">{{ gradeLabel(current.grade) }}</el-descriptions-item>
          <el-descriptions-item label="客户满意度">{{ current.satisfaction ? current.satisfaction + ' 星' : '-' }}</el-descriptions-item>
          <el-descriptions-item label="质检时间">{{ current.createTime }}</el-descriptions-item>
        </el-descriptions>

        <div class="section-title">问题项（点击「定位消息」可核对原文）</div>
        <el-empty v-if="issues.length === 0" description="未发现问题，服务规范" :image-size="70" />
        <div v-else class="issue-list">
          <div v-for="(item, idx) in issues" :key="idx" class="issue-item" :class="{ active: activeIssueIdx === idx }">
            <div class="issue-head">
              <span class="issue-rule">{{ item.rule }}</span>
              <el-tag type="danger" size="small">-{{ item.deduct }} 分</el-tag>
              <div class="flex-spacer" />
              <el-button v-if="item.messageId" type="primary" link size="small" @click="locateMessage(item, idx)">
                定位消息
              </el-button>
            </div>
            <div class="issue-detail">{{ item.detail }}</div>
          </div>
        </div>

        <div v-if="messageLoading" class="section-title">正在加载会话消息…</div>
        <template v-else-if="sessionMessages.length">
          <div class="section-title">会话消息（已定位的扣分消息以红色高亮）</div>
          <div class="msg-list">
            <div
              v-for="m in sessionMessages"
              :key="m.id"
              :ref="el => { if (String(m.id) === String(highlightId)) highlightEl = el }"
              :class="['msg-item', String(m.id) === String(highlightId) ? 'msg-item--hit' : '']"
            >
              <div class="msg-meta">
                <span>{{ roleLabel(m.senderType) }}</span>
                <span class="msg-time">{{ m.createTime }}</span>
              </div>
              <div class="msg-body">{{ m.content }}</div>
            </div>
          </div>
        </template>

        <div class="section-title">人工复核</div>
        <el-form label-width="80px">
          <el-form-item label="复核意见">
            <el-input v-model="reviewForm.remark" type="textarea" :rows="2" maxlength="500" show-word-limit
              placeholder="对质检结论的确认或申诉说明" />
          </el-form-item>
        </el-form>
        <div class="card-footer">
          <el-tag v-if="current.reviewStatus === 'reviewed'" type="success" size="small">
            已复核（{{ current.reviewer || '管理员' }}）
          </el-tag>
          <div class="flex-spacer" />
          <el-button type="primary" :loading="reviewing" @click="handleReview">确认复核</el-button>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { getQualityList, analyzeRecentQuality, reviewQuality, getSessionMessages } from '@/api/chat'

const rows = ref([]), loading = ref(false), analyzing = ref(false)
const pagination = reactive({ page: 1, pageSize: 10, total: 0 })
const filters = reactive({ reviewStatus: '', grade: '' })

const cardVisible = ref(false), cardLoading = ref(false), current = ref(null)
const issues = ref([])
const sessionMessages = ref([]), messageLoading = ref(false)
const highlightId = ref(null), activeIssueIdx = ref(null), highlightEl = ref(null)
const reviewing = ref(false)
const reviewForm = reactive({ remark: '' })

const SCORE_TAG = (score) => (score >= 90 ? 'success' : score >= 80 ? '' : score >= 60 ? 'warning' : 'danger')
const scoreTagType = SCORE_TAG
const GRADE_LABEL = { excellent: '优秀', good: '良好', pass: '合格', fail: '不合格' }
const gradeLabel = (g) => GRADE_LABEL[g] || '-'
const roleLabel = (t) => ({ customer: '客户', staff: '客服', ai: 'AI' }[String(t || '').toLowerCase()] || t)

function reload() {
  pagination.page = 1
  load()
}

async function load() {
  loading.value = true
  try {
    const res = await getQualityList({
      current: pagination.page,
      size: pagination.pageSize,
      reviewStatus: filters.reviewStatus || undefined,
      grade: filters.grade || undefined
    })
    rows.value = res.data?.records || []
    pagination.total = res.data?.total || 0
  } catch (e) {
    rows.value = []
    pagination.total = 0
  } finally {
    loading.value = false
  }
}

async function handleAnalyzeRecent() {
  analyzing.value = true
  try {
    const res = await analyzeRecentQuality(20)
    ElMessage.success(`本次质检 ${res.data ?? 0} 个会话`)
    load()
  } catch (e) {
    ElMessage.error('批量质检失败')
  } finally {
    analyzing.value = false
  }
}

async function openCard(row) {
  current.value = { ...row }
  reviewForm.remark = row.reviewRemark || ''
  issues.value = parseIssues(row.issues)
  sessionMessages.value = []
  highlightId.value = null
  activeIssueIdx.value = null
  cardVisible.value = true
  // 预先加载会话消息，便于点问题项立即定位
  messageLoading.value = true
  try {
    const res = await getSessionMessages(row.sessionId)
    sessionMessages.value = res.data || []
  } catch (e) {
    sessionMessages.value = []
  } finally {
    messageLoading.value = false
  }
}

function parseIssues(raw) {
  if (!raw) return []
  try {
    const list = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(list) ? list : []
  } catch (e) {
    return []
  }
}

async function locateMessage(item, idx) {
  activeIssueIdx.value = idx
  if (!sessionMessages.value.length) {
    messageLoading.value = true
    try {
      const res = await getSessionMessages(current.value.sessionId)
      sessionMessages.value = res.data || []
    } catch (e) {
      ElMessage.error('加载会话消息失败')
    } finally {
      messageLoading.value = false
    }
  }
  highlightId.value = item.messageId
  await nextTick()
  highlightEl.value?.scrollIntoView({ behavior: 'smooth', block: 'center' })
}

async function handleReview() {
  reviewing.value = true
  try {
    await reviewQuality(current.value.id, { reviewStatus: 'reviewed', remark: reviewForm.remark })
    ElMessage.success('复核完成')
    cardVisible.value = false
    load()
  } catch (e) {
    // 错误已由拦截器提示
  } finally {
    reviewing.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.search-card { margin-bottom: 16px; }
.search-bar { display: flex; gap: 8px; align-items: center; }
.flex-spacer { flex: 1; }
.section-title { font-size: 13px; font-weight: 600; margin: 16px 0 8px; }
.grade-text.excellent { color: #67c23a; }
.grade-text.good { color: #409eff; }
.grade-text.pass { color: #e6a23c; }
.grade-text.fail { color: #f56c6c; }
.issue-list { display: flex; flex-direction: column; gap: 8px; }
.issue-item {
  border: 1px solid var(--app-border, #ebeef5);
  border-radius: 6px;
  padding: 10px 12px;
}
.issue-item.active { border-color: #f56c6c; background: #fef0f0; }
.issue-head { display: flex; align-items: center; gap: 8px; }
.issue-rule { font-weight: 600; font-size: 13px; }
.issue-detail { font-size: 12px; color: #909399; margin-top: 6px; line-height: 1.6; }
.msg-list { max-height: 280px; overflow-y: auto; padding-right: 4px; }
.msg-item { padding: 8px 10px; border-radius: 6px; margin-bottom: 6px; background: var(--app-bg-soft, #f5f7fa); }
.msg-item--hit { background: #fef0f0; border: 1px solid #f56c6c; }
.msg-meta { font-size: 12px; color: #909399; display: flex; gap: 8px; margin-bottom: 4px; }
.msg-body { font-size: 13px; line-height: 1.6; word-break: break-word; }
.card-footer { display: flex; align-items: center; margin-top: 12px; }
</style>
