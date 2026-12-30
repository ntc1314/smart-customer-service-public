<template>
  <el-container class="main-layout tex-rich">
    <!-- 左侧菜单 -->
    <!-- 侧边栏与顶栏挂 glass-surface：支持 backdrop-filter 的浏览器上呈现
         半透明磨砂，不支持的浏览器回退为不透明白底（见 theme.css 第 4 节） -->
    <el-aside :width="isCollapse ? '64px' : '220px'" class="layout-aside glass-surface">
      <div class="logo-wrapper">
        <span class="logo-icon">
          <svg viewBox="0 0 1024 1024" fill="currentColor" xmlns="http://www.w3.org/2000/svg">
            <path d="M512 128c-211.7 0-384 172.3-384 384v224c0 35.3 28.7 64 64 64h64c35.3 0 64-28.7 64-64V608c0-35.3-28.7-64-64-64h-32v-32c0-158.8 129.2-288 288-288s288 129.2 288 288v32h-32c-35.3 0-64 28.7-64 64v128c0 35.3 28.7 64 64 64h64c35.3 0 64-28.7 64-64V512c0-211.7-172.3-384-384-384z" />
          </svg>
        </span>
        <span v-show="!isCollapse" class="logo-text">智能客服系统</span>
      </div>

      <!-- 菜单配色取自 theme.css 的 Token：
           底色透明以继承侧边栏背景，选中态用主色文字 + 主色淡底块 -->
      <el-menu
        :default-active="activeMenu"
        :collapse="isCollapse"
        :collapse-transition="false"
        router
        class="side-menu"
        background-color="transparent"
        text-color="#566072"
        active-text-color="#2563eb"
      >
        <!-- 管理员菜单 -->
        <template v-if="userStore.isAdmin">
          <el-menu-item index="/dashboard">
            <el-icon><DataAnalysis /></el-icon>
            <template #title>仪表盘</template>
          </el-menu-item>

          <el-menu-item index="/staff/list">
            <el-icon><User /></el-icon>
            <template #title>客服管理</template>
          </el-menu-item>

          <el-menu-item index="/workorder/list">
            <el-icon><Document /></el-icon>
            <template #title>工单管理</template>
          </el-menu-item>

          <el-menu-item index="/customer/list">
            <el-icon><UserFilled /></el-icon>
            <template #title>客户管理</template>
          </el-menu-item>

          <el-menu-item index="/ai/knowledge">
            <el-icon><Notebook /></el-icon>
            <template #title>知识库管理</template>
          </el-menu-item>

          <el-menu-item index="/ai/knowledge-gap">
            <el-icon><Warning /></el-icon>
            <template #title>知识缺口待办</template>
          </el-menu-item>

          <el-menu-item index="/ai/settings">
            <el-icon><Cpu /></el-icon>
            <template #title>AI 设置</template>
          </el-menu-item>

          <el-menu-item index="/chat/quality">
            <el-icon><DocumentChecked /></el-icon>
            <template #title>会话质检</template>
          </el-menu-item>

          <el-menu-item index="/report/operations">
            <el-icon><DataAnalysis /></el-icon>
            <template #title>运营报表</template>
          </el-menu-item>

          <el-menu-item index="/staff/schedule">
            <el-icon><Calendar /></el-icon>
            <template #title>排班管理</template>
          </el-menu-item>

          <el-menu-item index="/chat/history">
            <el-icon><ChatLineSquare /></el-icon>
            <template #title>历史对话</template>
          </el-menu-item>

          <el-sub-menu index="system">
            <template #title>
              <el-icon><Setting /></el-icon>
              <span>系统管理</span>
            </template>
            <el-menu-item index="/system/config">系统配置</el-menu-item>
            <el-menu-item index="/system/quick-replies">话术库</el-menu-item>
            <el-menu-item index="/system/monitor">系统监控</el-menu-item>
          </el-sub-menu>
        </template>

        <!-- 客服菜单 -->
        <template v-if="userStore.isStaff">
          <el-menu-item index="/chat/workbench">
            <el-icon><ChatDotRound /></el-icon>
            <template #title>工作台</template>
          </el-menu-item>

          <el-menu-item index="/workorder/list">
            <el-icon><Document /></el-icon>
            <template #title>工单管理</template>
          </el-menu-item>

          <el-menu-item index="/staff/performance">
            <el-icon><TrendCharts /></el-icon>
            <template #title>我的绩效</template>
          </el-menu-item>

          <el-menu-item index="/chat/history">
            <el-icon><ChatLineSquare /></el-icon>
            <template #title>历史对话</template>
          </el-menu-item>

          <el-menu-item index="/ai/knowledge">
            <el-icon><Notebook /></el-icon>
            <template #title>知识库</template>
          </el-menu-item>
        </template>
      </el-menu>
    </el-aside>

    <el-container class="right-container">
      <!-- 顶部栏 -->
      <el-header class="layout-header glass-surface">
        <div class="header-left">
          <el-icon class="collapse-btn" @click="toggleCollapse">
            <Expand v-if="isCollapse" />
            <Fold v-else />
          </el-icon>

          <el-breadcrumb separator="/">
            <el-breadcrumb-item :to="{ path: '/' }">首页</el-breadcrumb-item>
            <el-breadcrumb-item v-if="currentRoute.meta?.title">
              {{ currentRoute.meta.title }}
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <NotificationBell class="notification-bell" />

          <el-dropdown trigger="click" @command="handleCommand">
            <div class="user-info">
              <el-avatar :size="32" class="user-avatar">
                {{ userAvatar }}
              </el-avatar>
              <span class="user-name">{{ userStore.userInfo?.username || '用户' }}</span>
              <span v-if="userStore.isStaff" class="status-dot" :class="'status-' + (staffProfile?.onlineStatus || 'offline')" :title="staffOnlineStatusLabel"></span>
              <span v-if="userStore.isStaff" class="status-text">{{ staffOnlineStatusLabel }}</span>
              <el-icon><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled>
                  <el-icon><User /></el-icon>
                  {{ userStore.isAdmin ? '管理员' : '客服' }}
                </el-dropdown-item>
                <template v-if="userStore.isStaff">
                  <el-dropdown-item disabled>当前状态：{{ staffOnlineStatusLabel }}</el-dropdown-item>
                  <el-dropdown-item command="status:online">设为在线</el-dropdown-item>
                  <el-dropdown-item command="status:busy">设为忙碌</el-dropdown-item>
                  <el-dropdown-item command="status:offline">设为离线</el-dropdown-item>
                  <el-dropdown-item divided>
                    <div class="auto-accept-row" @click.stop>
                      <span>自动接单</span>
                      <el-switch
                        v-model="autoAccept"
                        inline-prompt
                        active-text="开"
                        inactive-text="关"
                        @change="toggleAutoAccept"
                      />
                    </div>
                  </el-dropdown-item>
                </template>
                <el-dropdown-item command="security">
                  <el-icon><Lock /></el-icon>
                  修改密码
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>
                  退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <!-- 内容区域 -->
      <el-main class="layout-main">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  DataAnalysis, User, Document, UserFilled, Notebook, Cpu,
  ChatLineSquare, ChatDotRound, TrendCharts, Lock, Warning, DocumentChecked, Calendar,
  Expand, Fold, ArrowDown, SwitchButton, Setting
} from '@element-plus/icons-vue'
import { ElMessageBox, ElMessage, ElNotification } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { useChatStore } from '@/stores/chat'
import { getSessionList, getWaitingQueue } from '@/api/chat'
import { getStaffByUserId, updateOnlineStatus, updateAutoAccept, heartbeat } from '@/api/staff'
import NotificationBell from '@/components/NotificationBell.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const chatStore = useChatStore()
// 侧边栏默认收起；用户手动展开后记入 localStorage（'0'=展开），刷新后保持其选择
const isCollapse = ref(localStorage.getItem('scs_sidebar_collapsed') !== '0')
const staffProfile = ref(null)
// 自动接单开关：默认开启（客服默认参与系统自动分配）；从客服档案读取，缺省视为开启
const autoAccept = ref(true)

const activeMenu = computed(() => route.path)
const currentRoute = computed(() => route)

const userAvatar = computed(() => {
  const name = userStore.userInfo?.username || 'U'
  return name.charAt(0).toUpperCase()
})
const staffOnlineStatusLabel = computed(() => ({ online: '在线', busy: '忙碌', offline: '离线' }[staffProfile.value?.onlineStatus] || '离线'))

// 心跳上报间隔（毫秒）。后端超时阈值为 90 秒，这里 30 秒报一次，
// 可容忍连续 2 次失败；后台标签页被浏览器节流到 1 分钟也仍在阈值内。
const HEARTBEAT_INTERVAL_MS = 30000
let heartbeatTimer = null

// 客服登录后持续上报心跳，只刷新 last_heartbeat，不改 online_status。
// 作用：客服手动设为「在线」后直接关闭浏览器时，后端靠心跳超时把它自动置为离线，
// 避免新会话继续分配给一个已经离开的人。刷新页面不受影响——刷新后重新上报即可。
function startHeartbeat() {
  if (heartbeatTimer || !staffProfile.value?.id) return
  const beat = () => heartbeat(staffProfile.value.id).catch(() => {})
  beat()
  heartbeatTimer = window.setInterval(beat, HEARTBEAT_INTERVAL_MS)
}

function stopHeartbeat() {
  if (heartbeatTimer) {
    window.clearInterval(heartbeatTimer)
    heartbeatTimer = null
  }
}

function toggleCollapse() {
  isCollapse.value = !isCollapse.value
  try {
    localStorage.setItem('scs_sidebar_collapsed', isCollapse.value ? '1' : '0')
  } catch (e) { /* 隐私模式等场景下写入失败可忽略 */ }
}

// ===== 转人工全局提醒 =====
// 背景：排队感知原本只存在于工作台页面的 500ms 轮询，客服切到其他页面
//（如「我的绩效」）后就无人监听，客户转人工完全没有提示。
// 方案：在布局层常驻一个低频轮询（不与工作台自身的高频轮询冲突），
// 发现新增等待会话时弹通知 + 蜂鸣提示音，点击通知直达工作台。
//
// 企业级对齐（参考 Zendesk / 网易七鱼 / 腾讯企点）：
//   ① 只在「在线」状态才通知（离线/忙碌不打扰）
//   ② 已在工作台时跳过（工作台自身有排队列表 + 接入按钮，全局通知多余）
//   ③ 用 sessionStorage 持久化已通知 ID，避免切页面后同一会话重复弹窗
//   轮询间隔与工作台自身一致（500ms），确保客户转人工后弹窗近乎实时；
//   即便如此也不重 Flood 网关：只在 online 且非工作台页才发起。
const QUEUE_POLL_INTERVAL_MS = 500
const QUEUE_NOTIFIED_KEY = 'scs_queue_notified_ids'
let queuePollTimer = null
let knownWaitingIds = new Set()
let queuePollInitialized = false

// 从 sessionStorage 恢复本轮浏览器会话已通知过的 ID（防重复弹窗）
function loadNotifiedIds() {
  try {
    const saved = sessionStorage.getItem(QUEUE_NOTIFIED_KEY)
    if (saved) knownWaitingIds = new Set(JSON.parse(saved))
  } catch (e) { /* 隐私模式等静默 */ }
}

// 持久化已通知 ID 到 sessionStorage（页面切换/刷新不丢失，关标签页自动清除）
function saveNotifiedIds() {
  try {
    sessionStorage.setItem(QUEUE_NOTIFIED_KEY, JSON.stringify([...knownWaitingIds]))
  } catch (e) { /* 静默 */ }
}

function playAlertSound() {
  try {
    const ctx = new (window.AudioContext || window.webkitAudioContext)()
    const osc = ctx.createOscillator()
    const gain = ctx.createGain()
    osc.connect(gain)
    gain.connect(ctx.destination)
    osc.type = 'sine'
    osc.frequency.setValueAtTime(880, ctx.currentTime)
    gain.gain.setValueAtTime(0.001, ctx.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.25, ctx.currentTime + 0.02)
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.6)
    osc.start()
    osc.stop(ctx.currentTime + 0.6)
    setTimeout(() => ctx.close().catch(() => {}), 1000)
  } catch (e) { /* 浏览器自动播放限制等场景静默失败 */ }
}

async function pollWaitingQueue() {
  // 企业级规则①：只在在线状态才感知排队（离线/忙碌不接收新客户分配）
  if (!staffProfile.value || staffProfile.value.onlineStatus !== 'online') return
  // 企业级规则②：已在工作台页面时跳过全局通知（工作台自身有完整的排队列表 + 一键接入）
  if (route.path === '/chat/workbench') return
  try {
    const res = await getWaitingQueue()
    const list = res.data?.records || []
    const ids = new Set(list.map(s => s.id))
    if (queuePollInitialized) {
      list.forEach(s => {
        if (!knownWaitingIds.has(s.id)) notifyNewWaiting(s)
      })
    }
    knownWaitingIds = ids
    saveNotifiedIds()
    queuePollInitialized = true
  } catch (e) { /* 单次轮询失败静默，下一轮重试 */ }
}

function notifyNewWaiting(session) {
  playAlertSound()
  const name = session.customerName || '客户'
  const sn = session.sessionId || ''
  ElNotification({
    title: '新的转人工请求',
    message: `${name} 正在排队等待接入${sn ? '（会话 ' + sn + '）' : ''}，点击前往工作台处理。`,
    type: 'warning',
    duration: 0,
    onClick: () => router.push('/chat/workbench')
  })
  if ('Notification' in window && Notification.permission === 'granted') {
    new Notification('智能客服：新的转人工请求', { body: `${name} 正在排队等待接入` })
  }
}

function startQueueWatch() {
  if (queuePollTimer) return
  loadNotifiedIds()
  pollWaitingQueue()
  queuePollTimer = window.setInterval(pollWaitingQueue, QUEUE_POLL_INTERVAL_MS)
}

function stopQueueWatch() {
  if (queuePollTimer) {
    window.clearInterval(queuePollTimer)
    queuePollTimer = null
  }
  // 不再清空 knownWaitingIds！改用 sessionStorage 持久化，
  // 这样切到其他页面再切回来不会对同一个等待会话重复弹窗
  saveNotifiedIds()
}

function handleCommand(command) {
  if (command.startsWith('status:')) {
    const onlineStatus = command.substring('status:'.length)
    if (!staffProfile.value?.id) {
      ElMessage.warning('未找到客服档案')
      return
    }
    updateOnlineStatus(staffProfile.value.id, onlineStatus)
      .then(() => {
        staffProfile.value.onlineStatus = onlineStatus
        // 立刻补一次心跳：从「离线/忙碌」切回「在线」时无需等下一个心跳周期就能被算作可接待
        heartbeat(staffProfile.value.id).catch(() => {})
        ElMessage.success('在线状态已更新')
      })
      .catch(error => ElMessage.error(error.message || '在线状态更新失败'))
    return
  }
  if (command === 'security') {
    router.push('/account/security')
    return
  }
  if (command === 'logout') {
    ElMessageBox.confirm('确定要退出登录吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    }).then(() => {
      userStore.logout()
      chatStore.clearAll()
      ElMessage.success('已退出登录')
      router.push('/login')
    }).catch(() => {})
  }
}

// 自动接单开关：开启=系统自动把转人工会话分配给该客服；关闭=仅手动从队列接待
function toggleAutoAccept(val) {
  if (!staffProfile.value?.id) {
    ElMessage.warning('未找到客服档案')
    autoAccept.value = !val
    return
  }
  updateAutoAccept(staffProfile.value.id, val)
    .then(() => {
      staffProfile.value.autoAccept = val
      ElMessage.success(val ? '已开启自动接单' : '已关闭自动接单（仅手动接待）')
    })
    .catch(error => {
      autoAccept.value = !val
      ElMessage.error(error.message || '自动接单设置失败')
    })
}

// 加载会话列表（客服角色）
onMounted(async () => {
  if (userStore.isStaff && userStore.userInfo?.id) {
    try {
      const staff = await getStaffByUserId(userStore.userInfo.id)
      staffProfile.value = staff.data
      // 同步自动接单开关：档案缺省视为开启（与企业一致）
      autoAccept.value = staff.data?.autoAccept !== false
      startHeartbeat()
    } catch (e) { /* 档案缺失时仍允许使用其他菜单 */ }
  }
  if (userStore.isStaff) {
    try {
      const res = await getSessionList({ status: 'ACTIVE' })
      chatStore.setSessions(res.data || [])
    } catch (e) {
      // 忽略加载失败
    }
    // 常驻排队监听：客服在任何页面都能收到转人工提醒
    startQueueWatch()
  }
})

// 退出登录 / 离开布局时停止心跳与排队监听，之后由后端心跳超时把该客服置为离线
onUnmounted(() => {
  stopHeartbeat()
  stopQueueWatch()
})
</script>

<style scoped>
.main-layout {
  height: 100vh;
  overflow: hidden;
  background: var(--app-bg);
  position: relative;
}

/* 自动接单开关行：标签左、开关右，占满下拉项宽度 */
.auto-accept-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  width: 100%;
}

/* 环境光晕：三团极淡的彩色渐变铺在最底层。
   这一层是磨砂效果的前提——纯白底上做模糊是看不出任何变化的，
   必须有色彩层次在背后才能被"折射"出来。
   纯 CSS 渐变 + 低频位移，无图片、无粒子、无滤镜，不影响答辩时的流畅度。
   透明度上限压到 .12：浅色底上 alpha 再高就会发"脏"。 */
.main-layout::before {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  background:
    radial-gradient(680px 420px at 6% -4%, rgba(37, 99, 235, 0.12), transparent 64%),
    radial-gradient(620px 420px at 100% 8%, rgba(139, 92, 246, 0.08), transparent 62%),
    radial-gradient(560px 380px at 62% 104%, rgba(8, 145, 178, 0.08), transparent 60%);
  animation: layout-breathe 26s var(--app-ease-settle) infinite alternate;
}

.main-layout::after {
  content: '';
  position: absolute;
  width: 520px;
  height: 520px;
  right: 12%;
  top: 18%;
  border-radius: 50%;
  pointer-events: none;
  background: radial-gradient(circle, rgba(71, 146, 255, .07), transparent 66%);
  filter: blur(18px);
  animation: layout-orbit 26s var(--app-ease-settle) infinite alternate;
}

@keyframes layout-breathe {
  from { opacity: .72; transform: scale(1); }
  to { opacity: 1; transform: scale(1.02); }
}

/* 位移幅度与 theme.css 里的 aura-drift 对齐（±40 / 28px），避免两套节奏互相打架 */
@keyframes layout-orbit {
  from { transform: translate3d(-40px, 24px, 0) scale(.94); }
  to { transform: translate3d(40px, -28px, 0) scale(1.06); }
}

/* 侧边栏：背景色交给 .glass-surface，这里不设 background-color，
   否则 scoped 选择器权重更高会把磨砂层覆盖掉 */
.layout-aside {
  border-right: 1px solid var(--app-border);
  transition: width 0.3s;
  overflow: hidden;
  position: relative;
  z-index: 1;
}

.logo-wrapper {
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0 16px;
  border-bottom: 1px solid var(--app-border);
}

/* 品牌标记：小尺寸元素上用纯色比渐变更利落 */
.logo-icon {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: var(--app-primary);
  color: #fff;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 6px;
  box-sizing: border-box;
  box-shadow: 0 2px 6px rgba(37, 99, 235, 0.28);
}

.logo-icon svg {
  width: 100%;
  height: 100%;
}

.logo-text {
  font-size: 15px;
  font-weight: 600;
  color: var(--app-text);
  margin-left: 10px;
  white-space: nowrap;
  /* 负字距：中文标题在 15px 以上收一点字距会更紧凑利落 */
  letter-spacing: -0.2px;
}

.side-menu {
  border-right: none;
  height: calc(100vh - 60px);
  overflow-y: auto;
}

.side-menu::-webkit-scrollbar {
  width: 0;
}

.side-menu {
  padding: 8px;
}

.side-menu .el-menu-item,
.side-menu :deep(.el-sub-menu__title) {
  height: 42px;
  line-height: 42px;
  margin-bottom: 2px;
  border-radius: 8px;
  font-size: 14px;
  transition: background-color 0.18s ease, color 0.18s ease;
}

/* 选中态：主色淡底块 + 字重加粗。
   浅色主题下淡底块本身对比已经足够，不再叠加左侧指示条，
   避免装饰元素过多 */
.side-menu .el-menu-item.is-active {
  background-color: var(--app-primary-soft) !important;
  font-weight: 600;
}

.side-menu .el-menu-item:hover,
.side-menu :deep(.el-sub-menu__title:hover) {
  background-color: rgba(16, 24, 40, 0.04) !important;
  color: var(--app-text) !important;
}

/* 折叠态下取消内边距，避免图标偏移 */
.side-menu.el-menu--collapse {
  padding: 8px 0;
}

/* 提升层级，压在 .main-layout::before 的光晕层之上，
   否则绝对定位的伪元素会盖住内容 */
.right-container {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  position: relative;
  z-index: 1;
}

/* 顶部栏：背景由 .glass-surface 提供，只靠 1px 底部描边分层。
   浅色主题下不需要投影，一条描边就足够干净 */
.layout-header {
  height: 60px;
  border-bottom: 1px solid var(--app-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
  z-index: 10;
  box-shadow: 0 1px 0 rgba(37, 99, 235, .04), 0 8px 28px rgba(42, 71, 110, .04);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.collapse-btn {
  font-size: 20px;
  cursor: pointer;
  color: var(--app-text-sub);
  transition: color 0.2s ease;
}

.collapse-btn:hover {
  color: var(--app-primary);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 20px;
}

.header-icon {
  font-size: 20px;
  cursor: pointer;
  color: var(--app-text-sub);
  transition: color 0.2s ease;
}

.header-icon:hover {
  color: var(--app-primary);
}

.msg-badge {
  line-height: 1;
}

.notification-bell {
  display: inline-flex;
  align-items: center;
  line-height: 1;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 6px;
  transition: background-color 0.3s;
}

.user-info:hover {
  background-color: rgba(16, 24, 40, 0.04);
}

.user-avatar {
  /* 与品牌标记同为纯主色，保持视觉统一 */
  background: var(--app-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.user-name {
  font-size: 14px;
  color: var(--app-text);
  max-width: 100px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}
.status-dot.status-online { background: #67c23a; }
.status-dot.status-busy { background: #e6a23c; }
.status-dot.status-offline { background: #909399; }
.status-text {
  font-size: 12px;
  color: var(--app-text-sub);
}

/* 内容区不设底色，透出 .main-layout::before 的环境光晕，
   这样白卡片浮在带色彩层次的背景上，磨砂与阴影才有依托 */
.layout-main {
  flex: 1;
  overflow: hidden;
  padding: 0;
  position: relative;
  background:
    linear-gradient(135deg, rgba(248, 252, 255, .74), rgba(238, 246, 255, .58)),
    var(--app-bg);
}

.layout-main::before {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  background-image:
    linear-gradient(var(--app-grid-color) 1px, transparent 1px),
    linear-gradient(90deg, var(--app-grid-color) 1px, transparent 1px);
  background-size: var(--app-grid-size) var(--app-grid-size);
  mask-image: linear-gradient(180deg, #000, transparent 92%);
  -webkit-mask-image: linear-gradient(180deg, #000, transparent 92%);
  z-index: 0;
}

.layout-main > * {
  position: relative;
  z-index: 1;
}
</style>
