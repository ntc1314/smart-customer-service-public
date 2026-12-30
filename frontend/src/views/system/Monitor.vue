<template><div class="system-monitor"><el-row :gutter="16" class="status-row"><el-col :xs="12" :sm="6" v-for="svc in services" :key="svc.name"><el-card class="status-card"><div class="status-content"><el-icon :size="28" :color="svc.online?'#67c23a':'#f56c6c'"><component :is="svc.online?'CircleCheckFilled':'CircleCloseFilled'" /></el-icon><div><div class="status-name">{{svc.label}}</div><el-tag :type="svc.online?'success':'danger'" size="small">{{svc.online?'运行中':'离线'}}</el-tag></div></div></el-card></el-col></el-row><el-row :gutter="16" class="stats-row"><el-col :span="12"><el-card><div class="stat-label">在线客服数</div><div class="stat-value">{{onlineStaff}}</div></el-card></el-col><el-col :span="12"><el-card><div class="stat-label">等待中会话数</div><div class="stat-value">{{waitingSessions}}</div></el-card></el-col></el-row></div></template>
<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { getSystemHealth, getAvailableStaff, getWaitingSessions } from '@/api/system'

// 服务健康：业务服务端口未对外暴露、网关 actuator 默认也不返回其他服务的组件明细，
// 因此改为"网关直接探活 + 业务服务按接口可达性推断"，避免把网关自身健康当成全系统健康（建议-10）
const services = ref([
  { name: 'gateway', label: '网关', online: false },
  { name: 'staff', label: '客服服务', online: false },
  { name: 'chat', label: '会话服务', online: false }
])
const onlineStaff = ref(0)
const waitingSessions = ref(0)

async function load() {
  const [healthResult, staffResult, sessionResult] = await Promise.allSettled([
    getSystemHealth(),
    getAvailableStaff(),
    getWaitingSessions()
  ])

  // 网关：/actuator/health 的 status 即为答案
  const gatewayUp = healthResult.status === 'fulfilled' &&
    ((healthResult.value.data || healthResult.value || {}).status === 'UP')
  // 客服 / 会话服务：对应业务接口能正常返回即视为在线
  services.value = [
    { name: 'gateway', label: '网关', online: gatewayUp },
    { name: 'staff', label: '客服服务', online: staffResult.status === 'fulfilled' },
    { name: 'chat', label: '会话服务', online: sessionResult.status === 'fulfilled' }
  ]

  // 处理在线客服
  if (staffResult.status === 'fulfilled') {
    const s = staffResult.value
    onlineStaff.value = Array.isArray(s.data) ? s.data.length : (s.data?.total ?? 0)
  }

  // 处理等待中会话
  if (sessionResult.status === 'fulfilled') {
    const w = sessionResult.value
    waitingSessions.value = Array.isArray(w.data) ? w.data.length : (w.data?.total ?? w.data?.records?.length ?? 0)
  }

  // 三项全部失败时才提示全局错误
  if (healthResult.status === 'rejected' && staffResult.status === 'rejected' && sessionResult.status === 'rejected') {
    ElMessage.error('系统监控数据获取失败')
  }
}

onMounted(load)
</script><style scoped>.status-row,.stats-row{margin-bottom:16px}.status-content{display:flex;align-items:center;gap:12px}.status-name{font-size:var(--app-fs-body);font-weight:500;margin-bottom:4px;color:var(--app-text)}.stat-label{color:var(--app-text-mute);font-size:var(--app-fs-sm)}
/* 监控数值：与仪表盘统计卡片同一档字号，等宽避免轮询刷新时抖动 */
.stat-value{font-size:var(--app-fs-display);font-weight:600;margin-top:8px;color:var(--app-text);line-height:1.15;letter-spacing:-0.8px;font-variant-numeric:tabular-nums}</style>
