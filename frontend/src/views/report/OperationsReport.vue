<template>
  <div class="page-container">
    <el-card class="search-card">
      <div class="search-bar">
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          unlink-panels
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width:280px"
        />
        <el-select v-model="staffFilter" placeholder="全部客服" clearable style="width:160px" @change="load">
          <el-option v-for="s in staffOptions" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
        <el-button type="primary" @click="load">查询</el-button>
        <div class="flex-spacer" />
        <el-button :disabled="!data" @click="exportCsv">导出 CSV</el-button>
      </div>
    </el-card>

    <!-- 指标卡 -->
    <el-row :gutter="16" class="metric-row">
      <el-col :span="6">
        <el-card shadow="hover" class="metric-card">
          <div class="metric-label">咨询量</div>
          <div class="metric-value">{{ summary.sessionCount ?? 0 }}</div>
          <div class="metric-sub">已结束 {{ summary.closedCount ?? 0 }} 个会话</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="hover" class="metric-card">
          <div class="metric-label">平均首次响应</div>
          <div class="metric-value">{{ summary.avgFirstResponseMinutes ?? '-' }}<span class="unit">分钟</span></div>
          <div class="metric-sub">客户首条 → 客服首条</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="hover" class="metric-card">
          <div class="metric-label">解决率</div>
          <div class="metric-value">{{ summary.resolveRate ?? 0 }}<span class="unit">%</span></div>
          <el-progress :percentage="Number(summary.resolveRate ?? 0)" :show-text="false" style="margin-top:6px" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="hover" class="metric-card">
          <div class="metric-label">平均满意度</div>
          <div class="metric-value">{{ summary.avgSatisfaction ?? '-' }}<span class="unit">星</span></div>
          <div class="metric-sub">有效评价 {{ summary.satisfactionCount ?? 0 }} 条</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16">
      <el-col :span="14">
        <el-card v-loading="loading">
          <template #header><span class="card-title">按日期</span></template>
          <el-table :data="byDate" size="small" stripe style="width:100%">
            <el-table-column prop="name" label="日期" width="120" />
            <el-table-column prop="sessionCount" label="咨询量" width="90" />
            <el-table-column prop="resolveRate" label="解决率(%)" width="110" />
            <el-table-column prop="avgFirstResponseMinutes" label="平均响应(分)" width="130" />
            <el-table-column prop="avgSatisfaction" label="满意度" />
          </el-table>
          <el-empty v-if="!loading && byDate.length===0" description="所选范围内暂无数据" />
        </el-card>
      </el-col>
      <el-col :span="10">
        <el-card v-loading="loading">
          <template #header><span class="card-title">按客服</span></template>
          <el-table :data="byStaff" size="small" stripe style="width:100%" @row-click="filteByStaffRow">
            <el-table-column prop="name" label="客服" width="110" />
            <el-table-column prop="sessionCount" label="咨询量" width="90" />
            <el-table-column prop="resolveRate" label="解决率(%)" />
            <el-table-column prop="avgSatisfaction" label="满意度" width="90" />
          </el-table>
          <div class="table-tip">点击某行可按该客服下钻筛选</div>
        </el-card>
      </el-col>
    </el-row>

    <el-card v-loading="intentLoading" style="margin-top:16px">
      <template #header>
        <span class="card-title">问题类型分布（TOP 10 识别意图）</span>
        <span class="table-tip" style="margin-left:8px">来源于 AI 意图识别记录</span>
      </template>
      <el-table :data="intentTop" size="small" stripe style="width:100%">
        <el-table-column prop="intent" label="问题类型 / 意图" min-width="200" />
        <el-table-column prop="count" label="出现次数" width="140" />
        <el-table-column label="占比" width="220">
          <template #default="{ row }">
            <el-progress :percentage="row.percent" :show-text="false" />
          </template>
        </el-table-column>
        <el-table-column label="" width="80">
          <template #default="{ row }">{{ row.percent }}%</template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!intentLoading && intentTop.length===0" description="暂无意图识别数据" :image-size="70" />
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import request from '@/api/request'
import { ElMessage } from 'element-plus'

const dateRange = ref([])
const staffFilter = ref(null)
const staffOptions = ref([])

const loading = ref(false)
const data = ref(null)
const summary = reactive({})
const byDate = ref([])
const byStaff = ref([])

const intentLoading = ref(false)
const intentTop = ref([])

async function load() {
  loading.value = true
  try {
    const params = {}
    if (dateRange.value?.length === 2) {
      params.startDate = dateRange.value[0]
      params.endDate = dateRange.value[1]
    }
    if (staffFilter.value) params.staffId = staffFilter.value
    const res = await request({ url: '/chat/report/operations', method: 'get', params })
    data.value = res.data
    Object.assign(summary, res.data?.summary || {})
    byDate.value = res.data?.byDate || []
    byStaff.value = res.data?.byStaff || []
    buildStaffOptions(res.data?.detail || [])
  } catch (e) {
    ElMessage.error('获取运营报表失败')
  } finally {
    loading.value = false
  }
}

function buildStaffOptions(detail) {
  const map = new Map()
  detail.forEach(row => {
    if (row.staffId && row.staffName && !map.has(row.staffId)) {
      map.set(row.staffId, row.staffName)
    }
  })
  staffOptions.value = [...map.entries()].map(([id, name]) => ({ id, name }))
}

function filteByStaffRow(row) {
  if (row.staffId) {
    staffFilter.value = row.staffId
    load()
  }
}

async function loadIntentStats() {
  intentLoading.value = true
  try {
    const res = await request({ url: '/ai/intent/records', method: 'get', params: { current: 1, size: 500 } })
    const records = res.data?.records || []
    const counter = new Map()
    records.forEach(r => {
      const key = r.recognizedIntent || 'unknown'
      counter.set(key, (counter.get(key) || 0) + 1)
    })
    const total = records.length || 1
    intentTop.value = [...counter.entries()]
      .sort((a, b) => b[1] - a[1])
      .slice(0, 10)
      .map(([intent, count]) => ({ intent, count, percent: Math.round((count * 1000) / total) / 10 }))
  } catch (e) {
    intentTop.value = []
  } finally {
    intentLoading.value = false
  }
}

/** 前端导出 CSV（含 BOM，Excel 打开不乱码） */
function exportCsv() {
  const d = data.value
  if (!d) return
  const lines = []
  lines.push(`运营报表,${d.startDate} 至 ${d.endDate}`)
  lines.push('')
  lines.push('汇总指标,值')
  lines.push(`咨询量,${d.summary.sessionCount}`)
  lines.push(`已结束会话,${d.summary.closedCount}`)
  lines.push(`解决率(%),${d.summary.resolveRate}`)
  lines.push(`平均首次响应(分钟),${d.summary.avgFirstResponseMinutes ?? ''}`)
  lines.push(`平均满意度(星),${d.summary.avgSatisfaction ?? ''}`)
  lines.push('')
  lines.push('按日期,咨询量,解决率(%),平均响应(分),平均满意度')
  ;(d.byDate || []).forEach(r => {
    lines.push([r.name, r.sessionCount, r.resolveRate, r.avgFirstResponseMinutes ?? '', r.avgSatisfaction ?? ''].join(','))
  })
  lines.push('')
  lines.push('按客服,咨询量,解决率(%),平均满意度')
  ;(d.byStaff || []).forEach(r => {
    lines.push([r.name, r.sessionCount, r.resolveRate, r.avgSatisfaction ?? ''].join(','))
  })
  const blob = new Blob(['\uFEFF' + lines.join('\n')], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `运营报表_${d.startDate}_${d.endDate}.csv`
  a.click()
  URL.revokeObjectURL(url)
  ElMessage.success('报表已导出')
}

onMounted(() => {
  load()
  loadIntentStats()
})
</script>

<style scoped>
.search-card { margin-bottom: 16px; }
.search-bar { display: flex; gap: 8px; align-items: center; }
.flex-spacer { flex: 1; }
.metric-row { margin-bottom: 16px; }
.metric-card { text-align: left; }
.metric-label { font-size: 13px; color: #909399; }
.metric-value { font-size: 28px; font-weight: 600; margin: 6px 0; }
.metric-value .unit { font-size: 13px; font-weight: 400; margin-left: 4px; color: #909399; }
.metric-sub { font-size: 12px; color: #909399; }
.card-title { font-weight: 600; }
.table-tip { font-size: 12px; color: #909399; margin-top: 8px; }
</style>
