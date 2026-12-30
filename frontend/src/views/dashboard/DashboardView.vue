<template>
  <div class="page-container">
    <!-- 页面头部：标题 + 说明 + 刷新入口。
         全站页面统一用这个结构，各页顶部间距才不会各写一套。 -->
    <div class="page-head">
      <div>
        <h2 class="page-title">仪表盘</h2>
        <p class="page-subtitle"><span class="system-pulse" aria-hidden="true"></span>系统运行概览 · 数据更新于 {{ updatedAt }}</p>
      </div>
      <el-button :loading="loading" @click="loadStats">
        <el-icon><Refresh /></el-icon>
        <span style="margin-left: 4px">刷新</span>
      </el-button>
    </div>

    <section class="dashboard-hero" aria-label="AI 服务运行状态">
      <div class="dashboard-hero-copy">
        <span class="hero-kicker"><span class="hero-kicker-dot"></span>AI SERVICE FABRIC</span>
        <h3>服务脉搏正在运行</h3>
        <p>AI 应答、人工协作与工单流转，共享同一条实时服务链路。</p>
      </div>
      <div class="dashboard-hero-stats">
        <div><span>今日会话</span><strong>{{ stats.todaySessions }}</strong></div>
        <div><span>在线客服</span><strong>{{ stats.onlineStaff }}</strong></div>
      </div>
      <div class="hero-orbit" aria-hidden="true">
        <span class="orbit-core"></span>
        <span class="orbit-particle orbit-particle--outer"></span>
        <span class="orbit-particle orbit-particle--inner"></span>
      </div>
    </section>

    <!-- 统计卡片：四个核心指标。
         排版遵循「小号标签在上、大号数值在下」——先说明这是什么，
         再给数字，比图标+数字左右并排的读取效率更高。
         用 v-for 渲染，避免四段近乎重复的模板。 -->
    <el-row :gutter="20" class="stat-row">
      <el-col v-for="card in statCards" :key="card.key" :xs="12" :sm="6">
        <div class="stat-card">
          <div class="stat-head">
            <span class="stat-label">{{ card.label }}</span>
            <span class="stat-icon" :class="`stat-icon--${card.tone}`">
              <el-icon :size="15"><component :is="card.icon" /></el-icon>
            </span>
          </div>
          <div class="stat-value tabular">{{ card.value }}<em v-if="card.suffix">{{ card.suffix }}</em></div>
          <div class="stat-hint">{{ card.hint }}</div>
        </div>
      </el-col>
    </el-row>

    <!-- 图表区域：左侧趋势图占 16 栏，右侧饼图占 8 栏 -->
    <el-row :gutter="20" class="chart-row">
      <el-col :xs="24" :lg="16">
        <el-card class="chart-card">
          <template #header>
            <div class="card-header">
              <span class="card-title">近 7 天趋势</span>
              <el-radio-group v-model="trendType" size="small" @change="updateTrendChart">
                <el-radio-button value="sessions">接待量</el-radio-button>
                <el-radio-button value="workorders">工单数</el-radio-button>
                <el-radio-button value="satisfaction">满意度</el-radio-button>
              </el-radio-group>
            </div>
          </template>
          <div ref="trendChartRef" class="chart-container"></div>
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="8">
        <el-card class="chart-card">
          <template #header>
            <span class="card-title">问题分类分布</span>
          </template>
          <div ref="pieChartRef" class="chart-container"></div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 最近工单 -->
    <el-card class="recent-card">
      <template #header>
        <div class="card-header">
          <span class="card-title">最近工单</span>
          <el-button type="primary" link @click="$router.push('/workorder/list')">
            查看全部 <el-icon><ArrowRight /></el-icon>
          </el-button>
        </div>
      </template>

      <el-table :data="recentOrders" style="width: 100%">
        <el-table-column prop="id" label="工单号" width="120" />
        <el-table-column prop="title" label="标题" min-width="200" show-overflow-tooltip />
        <el-table-column prop="customerName" label="客户" width="120" />
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" size="small">
              {{ getStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="100">
          <template #default="{ row }">
            <el-tag :type="getPriorityType(row.priority)" size="small">
              {{ getPriorityLabel(row.priority) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="180" />
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, nextTick } from 'vue'
import { ChatDotRound, User, Document, TrendCharts, ArrowRight, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts'
import { getWorkOrderStats } from '@/api/workorder'
import { getAiStats } from '@/api/ai'
import { getOnlineStaff } from '@/api/staff'
import { getSessionStats } from '@/api/chat'

const trendChartRef = ref(null)
const pieChartRef = ref(null)
let trendChart = null
let pieChart = null

const trendType = ref('sessions')

// 统计数据
const stats = reactive({
  todaySessions: 0,
  onlineStaff: 0,
  pendingOrders: 0,
  aiResolveRate: 0
})

const recentOrders = ref([])
const trendData = reactive({ sessions: [], workorders: [], satisfaction: [] })
const loading = ref(false)
// 数据刷新时间戳，展示在页面副标题里，答辩时能说明数据是实时拉取的
const updatedAt = ref('--:--')

// 四个统计卡片的配置集中在这里，模板用 v-for 渲染，
// 后续增删指标只改这个数组，不动模板结构
const statCards = computed(() => [
  {
    key: 'sessions',
    label: '今日接待量',
    value: stats.todaySessions,
    hint: '累计会话数',
    icon: ChatDotRound,
    tone: 'primary'
  },
  {
    key: 'staff',
    label: '在线客服数',
    value: stats.onlineStaff,
    hint: '当前可接待人数',
    icon: User,
    tone: 'success'
  },
  {
    key: 'orders',
    label: '待处理工单',
    value: stats.pendingOrders,
    hint: '需人工跟进',
    icon: Document,
    tone: 'warning'
  },
  {
    key: 'ai',
    label: 'AI 解决率',
    value: stats.aiResolveRate,
    suffix: '%',
    hint: '无需转人工占比',
    icon: TrendCharts,
    tone: 'info'
  }
])

// 状态/优先级映射
function getStatusType(status) {
  const map = { PENDING: 'warning', PROCESSING: 'primary', RESOLVED: 'success', CLOSED: 'info' }
  return map[status] || 'info'
}

function getStatusLabel(status) {
  const map = { PENDING: '待处理', PROCESSING: '处理中', RESOLVED: '已解决', CLOSED: '已关闭' }
  return map[status] || status
}

function getPriorityType(priority) {
  const map = { HIGH: 'danger', MEDIUM: 'warning', LOW: 'success' }
  return map[priority] || 'info'
}

function getPriorityLabel(priority) {
  const map = { HIGH: '高', MEDIUM: '中', LOW: '低' }
  return map[priority] || priority
}

// 初始化趋势图表
function initTrendChart() {
  if (!trendChartRef.value) return
  trendChart = echarts.init(trendChartRef.value)
  updateTrendChart()
}

// 更新趋势图表
function updateTrendChart() {
  if (!trendChart) return

  // 三种趋势各用一种语义色，取值与 theme.css 的 Token 保持一致。
  // ECharts 渲染到 canvas，读不到 CSS 变量，只能在这里写死同样的色值。
  const configs = {
    sessions: {
      title: '接待量',
      data: trendData.sessions,
      color: '#2563eb'
    },
    workorders: {
      title: '工单数',
      data: trendData.workorders,
      color: '#d97706'
    },
    satisfaction: {
      title: '满意度(%)',
      data: trendData.satisfaction,
      color: '#0f9d58'
    }
  }

  const config = configs[trendType.value]

  // 无数据时显示空状态
  if (!config.data || config.data.length === 0) {
    showEmptyChart(trendChart)
    return
  }

  const days = []
  for (let i = 6; i >= 0; i--) {
    const d = new Date()
    d.setDate(d.getDate() - i)
    days.push(`${d.getMonth() + 1}/${d.getDate()}`)
  }

  // 图表配色跟随浅色主题：
  // 去掉柱状图，只保留一条平滑折线 + 面积渐变。
  // 原来「柱+线」双系列叠同一份数据属于重复表达，视觉上很杂。
  trendChart.setOption({
    // 必须显式清掉空状态占位：
    // showEmptyChart 是用 notMerge 写入的 graphic 文本，而这里 setOption 走默认的
    // merge 模式，不会主动移除旧 graphic —— 页面首次挂载时数据还没回来会先渲染一次
    // 「暂无数据」，等接口返回后若不清理，就会变成「折线 + 暂无数据」叠加显示。
    graphic: null,
    tooltip: {
      trigger: 'axis',
      backgroundColor: '#ffffff',
      borderColor: '#e8eaef',
      borderWidth: 1,
      padding: [8, 12],
      textStyle: { color: '#1f2937', fontSize: 13 },
      // 悬浮时显示一条竖向参考线，比阴影块更精准
      axisPointer: {
        type: 'line',
        lineStyle: { color: '#d6dae3', width: 1, type: 'dashed' }
      },
      extraCssText: 'box-shadow: 0 4px 12px rgba(16,24,40,0.10); border-radius: 8px;'
    },
    grid: {
      top: 20,
      left: 8,
      right: 16,
      bottom: 4,
      containLabel: true
    },
    xAxis: {
      type: 'category',
      data: days,
      // 两端不留白，面积图正好铺满绘图区
      boundaryGap: false,
      axisLine: { lineStyle: { color: '#e8eaef' } },
      axisTick: { show: false },
      axisLabel: { color: '#8a93a6', fontSize: 12 }
    },
    yAxis: {
      type: 'value',
      axisLine: { show: false },
      axisTick: { show: false },
      // 只留横向虚线网格，纵向不画，减少视觉噪声
      splitLine: { lineStyle: { color: '#eef0f4', type: 'dashed' } },
      axisLabel: { color: '#8a93a6', fontSize: 12 }
    },
    series: [
      {
        name: config.title,
        type: 'line',
        data: config.data,
        smooth: 0.35,
        symbol: 'circle',
        symbolSize: 5,
        showSymbol: false,
        lineStyle: { color: config.color, width: 2.5 },
        itemStyle: { color: config.color, borderColor: '#fff', borderWidth: 2 },
        // 面积渐变：顶部带色、底部淡出，浅色背景下这是最干净的强调方式
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: config.color + '2e' },
            { offset: 1, color: config.color + '02' }
          ])
        },
        emphasis: { focus: 'series' }
      }
    ]
  }, true)
}

// 初始化饼图
function initPieChart() {
  if (!pieChartRef.value) return
  pieChart = echarts.init(pieChartRef.value)

  pieChart.setOption({
    // 调色盘：以主色蓝起头，其余取同色系与语义色，避免撞色刺眼
    color: ['#2563eb', '#0891b2', '#0f9d58', '#d97706', '#8b5cf6', '#64748b'],
    tooltip: {
      trigger: 'item',
      formatter: '{b}: {c} ({d}%)',
      backgroundColor: '#ffffff',
      borderColor: '#e8eaef',
      borderWidth: 1,
      padding: [8, 12],
      textStyle: { color: '#1f2937', fontSize: 13 },
      extraCssText: 'box-shadow: 0 4px 12px rgba(16,24,40,0.10); border-radius: 8px;'
    },
    legend: {
      orient: 'horizontal',
      bottom: 0,
      itemWidth: 8,
      itemHeight: 8,
      // 圆形图例点比默认的方块更精致
      icon: 'circle',
      itemGap: 14,
      textStyle: { color: '#8a93a6', fontSize: 12 }
    },
    series: [
      {
        name: '问题分类',
        type: 'pie',
        // 环形更细，中心留白更大，视觉上比实心饼图轻
        radius: ['58%', '78%'],
        center: ['50%', '43%'],
        avoidLabelOverlap: false,
        itemStyle: {
          borderRadius: 4,
          // 扇区间隔线取卡片白底，视觉上像被背景"切开"
          borderColor: '#ffffff',
          borderWidth: 2
        },
        label: { show: false },
        emphasis: {
          scaleSize: 4,
          label: { show: true, fontSize: 14, fontWeight: 600, color: '#1f2937' }
        },
        data: []
      }
    ]
  })
}

// 更新饼图数据
function updatePieChart(data) {
  if (!pieChart) return
  pieChart.setOption({
    graphic: null,
    series: [{ data }]
  })
}

// 图表空状态占位
function showEmptyChart(chart) {
  if (!chart) return
  chart.setOption({
    graphic: {
      type: 'text',
      left: 'center',
      top: 'center',
      style: {
        text: '暂无数据',
        fontSize: 14,
        fill: '#a9b1c1',
        textAlign: 'center'
      }
    }
  }, true)
}

// 加载统计数据
async function loadStats() {
  loading.value = true
  try {
    // 仪表盘只需要 4 个轻量请求：工单统计（含趋势+最近工单）、AI 统计、在线客服、会话统计
    const [orderStats, aiStat, onlineStaff, sessionStats] = await Promise.allSettled([
      getWorkOrderStats({ period: 'today' }),
      getAiStats({ period: 'today' }),
      getOnlineStaff(),
      getSessionStats()
    ])

    if (orderStats.status === 'fulfilled' && orderStats.value?.data) {
      const d = orderStats.value.data
      stats.pendingOrders = d.pendingCount ?? d.statusDistribution?.pending ?? 0
      recentOrders.value = d.recentOrders ?? []
    }
    if (aiStat.status === 'fulfilled' && aiStat.value?.data) {
      stats.aiResolveRate = aiStat.value.data.resolveRate ?? 0
    }
    if (onlineStaff.status === 'fulfilled' && onlineStaff.value?.data) {
      stats.onlineStaff = onlineStaff.value.data.length
    }
    if (sessionStats.status === 'fulfilled' && sessionStats.value?.data) {
      stats.todaySessions = sessionStats.value.data.todaySessions ?? 0
    }

    // 填充分类饼图：使用 AI 意图分布
    if (aiStat.status === 'fulfilled' && aiStat.value?.data?.intentDistribution) {
      const dist = aiStat.value.data.intentDistribution
      const pieData = Object.entries(dist).map(([name, value]) => ({ name, value }))
      if (pieData.length > 0) {
        updatePieChart(pieData)
      } else {
        showEmptyChart(pieChart)
      }
    } else {
      showEmptyChart(pieChart)
    }

    const dayKeys = []
    for (let i = 6; i >= 0; i--) {
      const d = new Date()
      d.setHours(0, 0, 0, 0)
      d.setDate(d.getDate() - i)
      dayKeys.push(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`)
    }
    const sessionTrend = sessionStats.status === 'fulfilled' ? (sessionStats.value?.data?.trend || {}) : {}
    const workOrderTrend = orderStats.status === 'fulfilled' ? (orderStats.value?.data?.trend || {}) : {}
    trendData.sessions = dayKeys.map(key => sessionTrend[key] || 0)
    trendData.workorders = dayKeys.map(key => workOrderTrend[key] || 0)
    // 会话表当前无满意度字段，保持 0；后续若增加评价数据，可改为从 sessionStats 读取
    trendData.satisfaction = dayKeys.map(() => 0)
    updateTrendChart()

    // 记录本次数据刷新时间，显示在页面副标题
    const now = new Date()
    updatedAt.value = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`
  } catch (e) {
    stats.todaySessions = 0
    stats.onlineStaff = 0
    stats.pendingOrders = 0
    stats.aiResolveRate = 0
    recentOrders.value = []
    ElMessage.error('获取仪表盘数据失败')
  } finally {
    loading.value = false
  }
}

// 窗口resize
function handleResize() {
  trendChart?.resize()
  pieChart?.resize()
}

onMounted(async () => {
  await nextTick()
  initTrendChart()
  initPieChart()
  loadStats()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  trendChart?.dispose()
  pieChart?.dispose()
})
</script>

<style scoped>
/* ---- 页面头部 ---- */
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 24px;
}

.system-pulse {
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-right: 7px;
  border-radius: 50%;
  background: var(--app-success);
  box-shadow: 0 0 0 4px rgba(15, 157, 88, .10), 0 0 14px rgba(15, 157, 88, .42);
  animation: pulse 2.8s ease-in-out infinite;
}

.dashboard-hero {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 148px;
  margin-bottom: 20px;
  padding: 26px 30px;
  overflow: hidden;
  border: 1px solid rgba(121, 181, 255, .34);
  border-radius: 16px;
  color: #eef6ff;
  background:
    radial-gradient(360px 180px at 86% 34%, rgba(52, 190, 211, .25), transparent 70%),
    linear-gradient(115deg, #0b2143 0%, #123a68 58%, #0a2a3d 100%);
  box-shadow: 0 18px 36px rgba(17, 54, 99, .18), inset 0 1px 0 rgba(255, 255, 255, .16);
}

.dashboard-hero::before {
  content: '';
  position: absolute;
  inset: 0;
  opacity: .28;
  background-image:
    linear-gradient(rgba(157, 207, 255, .12) 1px, transparent 1px),
    linear-gradient(90deg, rgba(157, 207, 255, .12) 1px, transparent 1px);
  background-size: 34px 34px;
  mask-image: linear-gradient(90deg, #000, transparent 78%);
  -webkit-mask-image: linear-gradient(90deg, #000, transparent 78%);
}

.dashboard-hero-copy,
.dashboard-hero-stats {
  position: relative;
  z-index: 1;
}

.hero-kicker {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: #8fd9e5;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 2px;
}

.hero-kicker-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #63e6c3;
  box-shadow: 0 0 0 4px rgba(99, 230, 195, .14), 0 0 16px rgba(99, 230, 195, .8);
  animation: hero-pulse 2.4s ease-in-out infinite;
}

.dashboard-hero h3 {
  margin: 12px 0 5px;
  color: #fff;
  font-size: 24px;
  font-weight: 650;
  letter-spacing: -.4px;
}

.dashboard-hero p {
  color: rgba(218, 235, 255, .78);
  font-size: 13px;
}

.dashboard-hero-stats {
  display: flex;
  gap: 28px;
  margin-right: 150px;
}

.dashboard-hero-stats div {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 74px;
}

.dashboard-hero-stats span { color: rgba(194, 220, 249, .68); font-size: 12px; }
.dashboard-hero-stats strong { color: #fff; font-size: 27px; font-weight: 600; font-variant-numeric: tabular-nums; }

.hero-orbit {
  position: absolute;
  right: 28px;
  top: 50%;
  width: 196px;
  height: 86px;
  border: 1px solid rgba(129, 213, 239, .34);
  border-radius: 50%;
  transform: translateY(-50%) rotate(18deg);
  box-shadow: 0 0 38px rgba(51, 178, 220, .2);
  animation: orbit-breathe 5.6s ease-in-out infinite;
}

.hero-orbit::before,
.hero-orbit::after {
  content: '';
  position: absolute;
  inset: -15px -20px;
  border: 1px solid rgba(108, 178, 255, .22);
  border-radius: 50%;
}

.hero-orbit::after {
  inset: 17px 29px;
  border-color: rgba(116, 238, 206, .35);
}

.orbit-core {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 10px;
  height: 10px;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: #f8ffff;
  box-shadow: 0 0 10px 3px rgba(199, 255, 246, .76), 0 0 34px 13px rgba(65, 205, 220, .36);
}

.orbit-particle {
  position: absolute;
  left: 0;
  top: 0;
  display: block;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 10px 3px rgba(150, 228, 255, .8);
  will-change: offset-distance;
}

.orbit-particle--outer {
  /* 与 .hero-orbit::before 外轨环严格同圆心同半径（中心 98,43 / rx 118 / ry 58） */
  offset-path: ellipse(118px 58px at 98px 43px);
  animation: orbit-star-outer 8.6s linear infinite;
}

.orbit-particle--inner {
  width: 4px;
  height: 4px;
  opacity: .78;
  /* 与 .hero-orbit::after 内轨环严格同圆心同半径（中心 98,43 / rx 69 / ry 26） */
  offset-path: ellipse(69px 26px at 98px 43px);
  animation: orbit-star-inner 5.8s linear infinite reverse;
}

@keyframes hero-pulse { 50% { transform: scale(1.18); opacity: .82; } }
@keyframes orbit-breathe {
  0%, 100% { opacity: .72; box-shadow: 0 0 26px rgba(51, 178, 220, .14); }
  50% { opacity: 1; box-shadow: 0 0 44px rgba(51, 178, 220, .28); }
}
@keyframes orbit-star-outer { to { offset-distance: 100%; } }
@keyframes orbit-star-inner { to { offset-distance: 100%; } }

@keyframes pulse {
  0%, 100% { opacity: .55; transform: scale(.86); }
  50% { opacity: 1; transform: scale(1); }
}

/* ---- 统计卡片 ----
   不用 el-card，因为 el-card 的 header/body 结构在这里是多余的。
   手写一个更轻的容器：白底 + 1px 描边 + 极淡阴影。 */
.stat-row {
  margin-bottom: 20px;
}

.stat-card {
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  padding: 18px 20px;
  box-shadow: var(--app-shadow-sm);
  transition: box-shadow 0.2s ease, border-color 0.2s ease, transform 0.2s ease;
  /* 顶部预留 3px，给 hover 时出现的主色条留位置 */
  position: relative;
  overflow: hidden;
}

.stat-card::before {
  content: '';
  position: absolute;
  inset: 0 0 auto;
  height: 2px;
  background: linear-gradient(90deg, rgba(37, 99, 235, .55), rgba(8, 145, 178, .18), transparent);
  opacity: .7;
}

/* hover 时轻微上浮 + 阴影加深，是唯一的交互动效，开销极低 */
.stat-card:hover {
  box-shadow: var(--app-shadow);
  border-color: var(--app-border-strong);
  transform: translateY(-2px);
}

.stat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.stat-label {
  font-size: var(--app-fs-sm);
  color: var(--app-text-mute);
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 图标退为小尺寸的辅助标记：浅色底 + 同色图标。
   上一版 54px 的大色块抢走了数值的视觉焦点，这里缩到 26px。 */
.stat-icon {
  width: 26px;
  height: 26px;
  border-radius: var(--app-radius-sm);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.stat-icon--primary {
  background: var(--app-primary-soft);
  color: var(--app-primary);
}

.stat-icon--success {
  background: var(--app-success-soft);
  color: var(--app-success);
}

.stat-icon--warning {
  background: var(--app-warning-soft);
  color: var(--app-warning);
}

.stat-icon--info {
  background: var(--app-info-soft);
  color: var(--app-info);
}

/* 数值是卡片的绝对主角：字号最大、字重 600、负字距收紧 */
.stat-value {
  font-size: var(--app-fs-display);
  font-weight: 600;
  color: var(--app-text);
  line-height: 1.15;
  letter-spacing: -0.8px;
  margin-top: 12px;
}

/* 百分号等单位用小一号、浅一档的样式，不与数字争主次 */
.stat-value em {
  font-style: normal;
  font-size: 17px;
  font-weight: 500;
  color: var(--app-text-mute);
  margin-left: 2px;
  letter-spacing: 0;
}

.stat-hint {
  font-size: var(--app-fs-xs);
  color: var(--app-text-mute);
  margin-top: 6px;
}

.chart-row {
  margin-bottom: 20px;
}

/* 图表卡片：等高，避免左右两张卡底边不齐 */
.chart-card {
  margin-bottom: 0;
  height: 100%;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 24px;
}

.card-title {
  font-size: var(--app-fs-h2);
  font-weight: 600;
  color: var(--app-text);
  letter-spacing: -0.2px;
}

.chart-container {
  height: 300px;
  width: 100%;
}

.recent-card {
  margin-bottom: 0;
}

/* 表格所在卡片取消内边距，让表格自身贴边，
   由 el-table 的单元格 padding 提供留白 */
.recent-card :deep(.el-card__body) {
  padding: 4px 0 0;
}

.recent-card :deep(.el-table__cell) {
  padding-left: 20px;
}

/* 小屏下图表卡片之间补回竖向间距（el-row 的 gutter 只作用于横向） */
@media (max-width: 1199px) {
  .chart-row .el-col {
    margin-bottom: 20px;
  }

  .chart-row .el-col:last-child {
    margin-bottom: 0;
  }
}

@media (max-width: 720px) {
  .dashboard-hero { align-items: flex-start; flex-direction: column; gap: 22px; }
  .dashboard-hero-stats { margin-right: 0; }
  .hero-orbit { right: -30px; top: 42%; opacity: .7; }
}
</style>
