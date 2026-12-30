<template>
  <div class="page-container">
    <el-card class="filter-card">
      <div class="search-bar">
        <el-date-picker v-model="dateRange" type="daterange" range-separator="至"
          start-placeholder="开始日期" end-placeholder="结束日期"
          value-format="YYYY-MM-DD" style="width:260px" />
        <el-select v-model="selectedStaff" placeholder="选择客服" clearable style="width:160px">
          <el-option label="全部客服" value="" />
          <el-option v-for="s in staffOptions" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="loadData">查询</el-button>
        <el-button :loading="exporting" @click="exportData">导出报表</el-button>
      </div>
    </el-card>

    <el-skeleton v-if="loading" :rows="3" animated class="metric-row" />
    <el-row v-else :gutter="16" class="metric-row">
      <el-col :xs="12" :sm="6" v-for="item in metricCards" :key="item.label">
        <el-card class="metric-card" shadow="hover">
          <div class="metric-value" :style="{color:item.color}">{{ item.value }}</div>
          <div class="metric-label">{{ item.label }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="20">
      <el-col :span="12">
        <el-card>
          <template #header><span class="card-title">接待量趋势</span></template>
          <div ref="sessionChartRef" class="chart-container" />
        </el-card>
      </el-col>
      <el-col :span="12">
        <el-card>
          <template #header><span class="card-title">满意度趋势</span></template>
          <div ref="satisfactionChartRef" class="chart-container" />
        </el-card>
      </el-col>
    </el-row>

    <el-divider content-position="left">
      <span class="realtime-title">
        团队实时概览
        <el-tag :type="liveConnected ? 'success' : 'info'" size="small" effect="plain" class="realtime-badge">
          {{ liveConnected ? 'WebSocket 实时' : '连接中…' }}
        </el-tag>
      </span>
    </el-divider>

    <el-skeleton v-if="loading" :rows="2" animated class="metric-row" />
    <el-row v-else :gutter="16" class="metric-row">
      <el-col :xs="12" :sm="6" :md="4" v-for="rc in realtimeCards" :key="rc.label">
        <el-card class="metric-card" shadow="hover">
          <div class="metric-value" :style="{color:rc.color}">{{ rc.value }}</div>
          <div class="metric-label">{{ rc.label }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="20">
      <el-col :span="14">
        <el-card>
          <template #header><span class="card-title">在线客服数（实时）</span></template>
          <div ref="onlineTrendChartRef" class="chart-container" />
        </el-card>
      </el-col>
      <el-col :span="10">
        <el-card>
          <template #header><span class="card-title">客服绩效排行（满意度）</span></template>
          <el-table :data="ranking" size="small" max-height="300" empty-text="暂无数据">
            <el-table-column type="index" label="排名" width="56" />
            <el-table-column prop="staffName" label="客服" min-width="80" />
            <el-table-column label="满意度" width="80">
              <template #default="{ row }">{{ row.satisfaction != null ? Number(row.satisfaction).toFixed(2) : '-' }}</template>
            </el-table-column>
            <el-table-column prop="sessionCount" label="接待数" width="72" />
            <el-table-column label="平均首响" width="92">
              <template #default="{ row }">{{ row.avgResponseTime != null ? Number(row.avgResponseTime).toFixed(1) + 's' : '-' }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick, computed } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts'
import { getStaffPerformance, getStaffList, exportStaffPerformance } from '@/api/staff'
import { getPerformanceDashboard } from '@/api/performance'
import { createChatWebSocket } from '@/utils/websocket'

const dateRange = ref([]), selectedStaff = ref(''), staffOptions = ref([])
const exporting = ref(false)
const loading = ref(true)
const metricCards = ref([])
const sessionChartRef = ref(null), satisfactionChartRef = ref(null)
let sessionChart = null, satisfactionChart = null

// ── I7 实时看板：订阅 WebSocket PERFORMANCE_DASHBOARD ──
const liveConnected = ref(false)
const realtime = ref({
  totalSessions: '-', todaySessions: '-', avgResponseTime: '-', avgSatisfaction: '-', onlineStaff: '-'
})
const ranking = ref([])
const onlineTrendChartRef = ref(null)
let onlineTrendChart = null
const onlineTrendXs = ref([])
const onlineTrendYs = ref([])
const realtimeCards = computed(() => ([
  { label: '接待总数', value: realtime.value.totalSessions, color: '#2563eb' },
  { label: '今日接待', value: realtime.value.todaySessions, color: '#0891b2' },
  { label: '平均首响', value: realtime.value.avgResponseTime, color: '#0f9d58' },
  { label: '团队满意度', value: realtime.value.avgSatisfaction, color: '#d97706' },
  { label: '在线客服', value: realtime.value.onlineStaff, color: '#dc2626' }
]))

function fmt(v, unit = '') { return v == null ? '-' : (Number(v).toFixed(1) + unit) }

// ECharts 渲染到 canvas，读不到 CSS 变量，配色只能在 option 里写死。
// 这里的取值与 theme.css / 仪表盘保持一致，全站图表才是同一套视觉。
const CHART_COLORS = {
  text: '#1f2937',
  label: '#8a93a6',
  axis: '#e8eaef',
  split: '#eef0f4',
  pointer: '#d6dae3',
  card: '#ffffff'
}

// 折线图公共配置：坐标轴、网格、tooltip 全站统一，
// 只有主色和 y 轴范围按图表语义单独传入。
function lineChartOption(seriesName, color, yAxisExtra = {}) {
  return {
    tooltip: {
      trigger: 'axis',
      backgroundColor: CHART_COLORS.card,
      borderColor: CHART_COLORS.axis,
      borderWidth: 1,
      padding: [8, 12],
      textStyle: { color: CHART_COLORS.text, fontSize: 13 },
      axisPointer: {
        type: 'line',
        lineStyle: { color: CHART_COLORS.pointer, width: 1, type: 'dashed' }
      },
      extraCssText: 'box-shadow: 0 4px 12px rgba(16,24,40,0.10); border-radius: 8px;'
    },
    grid: { left: '3%', right: '4%', bottom: '3%', top: 24, containLabel: true },
    xAxis: {
      type: 'category',
      data: [],
      // 两端不留白，面积图正好铺满绘图区
      boundaryGap: false,
      axisLine: { lineStyle: { color: CHART_COLORS.axis } },
      axisTick: { show: false },
      axisLabel: { color: CHART_COLORS.label, fontSize: 12 }
    },
    yAxis: {
      type: 'value',
      axisLine: { show: false },
      axisTick: { show: false },
      // 只留横向虚线网格，纵向不画，减少视觉噪声
      splitLine: { lineStyle: { color: CHART_COLORS.split, type: 'dashed' } },
      axisLabel: { color: CHART_COLORS.label, fontSize: 12 },
      ...yAxisExtra
    },
    series: [{
      name: seriesName,
      type: 'line',
      data: [],
      smooth: true,
      symbol: 'circle',
      symbolSize: 5,
      showSymbol: false,
      lineStyle: { color, width: 2.5 },
      itemStyle: { color, borderColor: '#fff', borderWidth: 2 },
      // 面积渐变：顶部带色、底部淡出，浅色背景下最干净的强调方式
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: color + '2e' },
          { offset: 1, color: color + '02' }
        ])
      }
    }]
  }
}

function initSessionChart() {
  if (!sessionChartRef.value) return
  sessionChart = echarts.init(sessionChartRef.value)
  sessionChart.setOption(lineChartOption('接待量', '#2563eb'))
}

function initSatisfactionChart() {
  if (!satisfactionChartRef.value) return
  satisfactionChart = echarts.init(satisfactionChartRef.value)
  satisfactionChart.setOption(lineChartOption('满意度', '#d97706', { min: 0, max: 5 }))
}

function initOnlineTrendChart() {
  if (!onlineTrendChartRef.value) return
  onlineTrendChart = echarts.init(onlineTrendChartRef.value)
  onlineTrendChart.setOption(lineChartOption('在线客服数', '#dc2626', { min: 0 }))
}

// 把后端 PerformanceDashboardVO 落到实时区（WS 推送与 HTTP 首屏快照共用）
function applyDashboard(vo) {
  if (!vo) return
  realtime.value = {
    totalSessions: vo.totalSessions ?? '-',
    todaySessions: vo.todaySessions ?? '-',
    avgResponseTime: vo.avgResponseTime != null ? Number(vo.avgResponseTime).toFixed(1) + 's' : '-',
    avgSatisfaction: vo.avgSatisfaction != null ? Number(vo.avgSatisfaction).toFixed(2) : '-',
    onlineStaff: vo.onlineStaff ?? '-'
  }
  ranking.value = vo.ranking || []
  const t = new Date(vo.timestamp || Date.now()).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
  onlineTrendXs.value.push(t)
  onlineTrendYs.value.push(vo.onlineStaff ?? 0)
  if (onlineTrendXs.value.length > 20) { onlineTrendXs.value.shift(); onlineTrendYs.value.shift() }
  onlineTrendChart?.setOption({ xAxis: { data: onlineTrendXs.value }, series: [{ data: onlineTrendYs.value }] })
}

let perfWs = null
function initPerfWs() {
  perfWs = createChatWebSocket({
    onMessage: (data) => {
      const type = String(data.type || data.eventType || '').toLowerCase()
      if (type === 'perf_subscribed') { liveConnected.value = true; return }
      if (type === 'performance_dashboard') {
        liveConnected.value = true
        applyDashboard(data.data || data)
      }
    },
    onOpen: () => { perfWs?.send({ type: 'subscribe_perf' }) },
    onClose: () => { liveConnected.value = false }
  })
  perfWs.connect()
}

async function loadRealtimeSnapshot() {
  try {
    const res = await getPerformanceDashboard()
    if (res.data) applyDashboard(res.data)
  } catch (e) { /* 非致命：等 WS 推送补齐 */ }
}

async function loadData() {
  loading.value = true
  try {
    const staffRequest = getStaffList({ current: 1, size: 100 })
    const perfRequest = getStaffPerformance({ startDate: dateRange.value?.[0], endDate: dateRange.value?.[1], staffId: selectedStaff.value || undefined })
    const [staffResult, perfResult] = await Promise.allSettled([staffRequest, perfRequest])
    if (staffResult.status === 'fulfilled') {
      staffOptions.value = staffResult.value.data?.records || []
    }
    if (perfResult.status !== 'fulfilled') {
      metricCards.value = []
      ElMessage.error('获取绩效数据失败')
      return
    }
    try {
      const s = perfResult.value.data || {}
      // 配色取自 theme.css 的语义色，与仪表盘统计卡片同一套
      metricCards.value = [
        { label: '接待会话数', value: s.sessionCount ?? '-', color: '#2563eb' },
        { label: '平均响应时长', value: fmt(s.avgResponseTime, '秒'), color: '#0f9d58' },
        { label: '满意度均分', value: fmt(s.satisfactionScore, '/5'), color: '#d97706' },
        { label: '已解决工单', value: s.resolvedWorkOrderCount ?? '-', color: '#0891b2' }
      ]
      const st = s.sessionTrend || [], ft = s.satisfactionTrend || []
      sessionChart?.setOption({ xAxis: { data: st.map(x => x.date) }, series: [{ data: st.map(x => x.count) }] })
      satisfactionChart?.setOption({ xAxis: { data: ft.map(x => x.date) }, series: [{ data: ft.map(x => x.score) }] })
    } catch (e) {
      ElMessage.error('获取绩效数据失败')
    }
  } finally {
    loading.value = false
  }
}

function csvCell(value) {
  const text = value == null ? '' : String(value)
  return `"${text.replace(/"/g, '""')}"`
}

async function exportData() {
  exporting.value = true
  try {
    const result = await exportStaffPerformance({ startDate: dateRange.value?.[0], endDate: dateRange.value?.[1] })
    const rows = Array.isArray(result.data) ? result.data : []
    const headers = ['客服ID', '统计日期', '接待量', '平均响应时长', '满意度', '已解决工单']
    const lines = [headers.map(csvCell).join(',')]
    rows.forEach(row => lines.push([
      row.staffId, row.statDate || row.date, row.totalSessionCount || row.sessionCount,
      row.avgResponseTime, row.satisfactionScore, row.resolvedWorkOrderCount
    ].map(csvCell).join(',')))
    const blob = new Blob([`\uFEFF${lines.join('\n')}`], { type: 'text/csv;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `客服绩效_${new Date().toISOString().slice(0, 10)}.csv`
    link.click()
    URL.revokeObjectURL(url)
    ElMessage.success(`已导出 ${rows.length} 条记录`)
  } catch {
    ElMessage.error('绩效报表导出失败')
  } finally {
    exporting.value = false
  }
}

function handleResize() { sessionChart?.resize(); satisfactionChart?.resize(); onlineTrendChart?.resize() }
onMounted(async () => {
  await nextTick()
  initSessionChart()
  initSatisfactionChart()
  initOnlineTrendChart()
  await loadData()
  await loadRealtimeSnapshot()
  initPerfWs()
  window.addEventListener('resize', handleResize)
})
onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  sessionChart?.dispose()
  satisfactionChart?.dispose()
  onlineTrendChart?.dispose()
  perfWs?.close()
})
</script>

<style scoped>
.filter-card { margin-bottom: 16px; }
.metric-row { margin-bottom: 20px; margin-top: 16px; }
.metric-card { text-align: center; }
.metric-value { font-size: 28px; font-weight: 700; line-height: 1.2; }
.metric-label { font-size: 13px; color: var(--app-text-mute); margin-top: 8px; }
.card-title { font-size: 15px; font-weight: 600; color: var(--app-text); }
.chart-container { height: 300px; width: 100%; }
.realtime-title { display: inline-flex; align-items: center; gap: 8px; font-size: 15px; font-weight: 600; color: var(--app-text); }
.realtime-badge { margin-left: 4px; }
</style>
