<template>
  <div class="page-container">
    <!-- 搜索栏 -->
    <el-card class="search-card">
      <div class="search-bar">
        <el-input
          v-model="searchForm.keyword"
          placeholder="搜索工单号/标题"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
          @input="onKeywordInput"
        />
        <el-select v-model="searchForm.status" placeholder="状态" clearable style="width: 120px">
          <el-option label="待处理" value="PENDING" />
          <el-option label="处理中" value="PROCESSING" />
          <el-option label="已解决" value="RESOLVED" />
          <el-option label="已关闭" value="CLOSED" />
        </el-select>
        <el-select v-model="searchForm.priority" placeholder="优先级" clearable style="width: 120px">
          <el-option label="高" value="HIGH" />
          <el-option label="中" value="MEDIUM" />
          <el-option label="低" value="LOW" />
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

    <!-- 表格 -->
    <el-card>
      <el-table :data="tableData" stripe v-loading="loading" style="width: 100%">
        <el-table-column prop="id" label="工单号" width="140">
          <template #default="{ row }">
            <el-link type="primary" @click="goDetail(row.id)">{{ row.id }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip />
        <el-table-column prop="customerName" label="客户" width="120" />
        <el-table-column prop="assignedTo" label="处理人" width="120" />
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusMap[row.status]?.type" size="small">
              {{ statusMap[row.status]?.label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="100">
          <template #default="{ row }">
            <el-tag :type="priorityMap[row.priority]?.type" size="small">
              {{ priorityMap[row.priority]?.label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="SLA 时限" width="140">
          <template #default="{ row }">
            <el-tag v-if="isFinished(row.status)" type="info" size="small">已结束</el-tag>
            <el-tooltip v-else :content="slaTooltip(row)" placement="top">
              <el-tag :type="slaTagType(row)" size="small" effect="dark">{{ slaText(row) }}</el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="180" />
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="goDetail(row.id)">查看</el-button>
            <el-button
              v-if="row.status === 'PENDING'"
              type="warning"
              link
              size="small"
              :loading="claimingId === row.id"
              @click="handleClaim(row)"
            >
              领取
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper">
        <el-pagination
          v-model:current-page="pagination.page"
          v-model:page-size="pagination.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="pagination.total"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="loadData"
          @current-change="loadData"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { Search, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useDebounceFn } from '@vueuse/core'
import { getWorkOrderList, claimWorkOrder } from '@/api/workorder'

const router = useRouter()
const loading = ref(false)
// P2·前端防抖：关键字输入停止 400ms 后才触发查询，避免连续输入频繁打后端
const onKeywordInput = useDebounceFn(() => loadData(), 400)

const searchForm = reactive({
  keyword: '',
  status: '',
  priority: '',
  dateRange: []
})

const pagination = reactive({ page: 1, pageSize: 10, total: 0 })
const tableData = ref([])
const claimingId = ref(null)

const statusMap = {
  PENDING: { label: '待处理', type: 'warning' },
  PROCESSING: { label: '处理中', type: 'primary' },
  TRANSFERRED: { label: '已转派', type: 'primary' },
  RESOLVED: { label: '已解决', type: 'success' },
  CLOSED: { label: '已关闭', type: 'info' }
}

const priorityMap = {
  HIGH: { label: '高', type: 'danger' },
  MEDIUM: { label: '中', type: 'warning' },
  LOW: { label: '低', type: 'success' }
}

async function loadData() {
  loading.value = true
  try {
    const res = await getWorkOrderList({
      page: pagination.page,
      pageSize: pagination.pageSize,
      keyword: searchForm.keyword,
      status: searchForm.status || undefined,
      priority: searchForm.priority || undefined
    })
    tableData.value = res.data?.records || res.data || []
    pagination.total = res.data?.total || 0
  } catch (e) {
    tableData.value = []
    pagination.total = 0
    ElMessage.error('工单服务暂不可用')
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
  searchForm.status = ''
  searchForm.priority = ''
  searchForm.dateRange = []
  handleSearch()
}

function goDetail(id) {
  router.push(`/workorder/${id}`)
}

async function handleClaim(row) {
  if (claimingId.value) return
  claimingId.value = row.id
  try {
    const operator = JSON.parse(localStorage.getItem('userInfo') || '{}').username || 'current-user'
    await claimWorkOrder(row.id, operator)
    ElMessage.success('已领取工单，请在详情中处理')
    loadData()
  } catch (e) {
    // 错误已由拦截器处理
  } finally {
    claimingId.value = null
  }
}

onMounted(() => {
  loadData()
  // SLA 倒计时每 30 秒自刷新一次，无需等待接口轮询
  slaTimer = setInterval(() => { nowTick.value = Date.now() }, 30000)
})

onUnmounted(() => {
  if (slaTimer) clearInterval(slaTimer)
})

/* ===== SLA 倒计时（V28：responseDeadline / resolveDeadline / slaStatus）===== */
const nowTick = ref(Date.now())
let slaTimer = null
const FINISHED_STATUS = ['resolved', 'closed']

const isFinished = (status) => FINISHED_STATUS.includes(String(status || '').toLowerCase())

function slaRemainMs(row) {
  if (!row.resolveDeadline) return null
  const deadline = new Date(row.resolveDeadline).getTime()
  if (Number.isNaN(deadline)) return null
  return deadline - nowTick.value
}

function slaText(row) {
  const ms = slaRemainMs(row)
  if (ms === null) return '未设置'
  const minutes = Math.floor(Math.abs(ms) / 60000)
  const readable = minutes < 60
    ? `${minutes} 分钟`
    : minutes < 1440
      ? `${Math.floor(minutes / 60)} 小时`
      : `${Math.floor(minutes / 1440)} 天`
  return ms >= 0 ? `剩 ${readable}` : `超时 ${readable}`
}

function slaTagType(row) {
  const ms = slaRemainMs(row)
  if (ms === null) return 'info'
  if (ms < 0) return 'danger'
  return String(row.slaStatus || '').toLowerCase() === 'warning' ? 'warning' : 'success'
}

function slaTooltip(row) {
  return `首次响应截止：${row.responseDeadline || '-'}；解决截止：${row.resolveDeadline || '-'}`
}
</script>

<style scoped>
.search-card {
  margin-bottom: 16px;
}

.search-card :deep(.el-card__body) {
  padding: 16px 20px;
}
</style>
