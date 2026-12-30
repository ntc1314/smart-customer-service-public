<template>
  <el-dropdown trigger="click" @visible-change="onVisible">
    <span class="bell">
      <el-badge :value="unreadCount" :hidden="!unreadCount">
        <el-icon><Bell /></el-icon>
      </el-badge>
    </span>
    <template #dropdown>
      <el-dropdown-menu class="notification-menu">
        <div class="notification-head">
          <span>未读通知</span>
          <el-button link size="small" @click.stop="readAll">全部已读</el-button>
        </div>
        <el-dropdown-item
          v-for="item in notifications"
          :key="item.id"
          class="notification-item"
          @click="handleClick(item)"
        >
          <div class="notification-row">
            <div class="notification-text">{{ item.title || item.content || item.message }}</div>
            <el-button link size="small" @click.stop="readOne(item.id)">标记已读</el-button>
          </div>
        </el-dropdown-item>
        <el-dropdown-item v-if="!notifications.length" disabled>暂无未读通知</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { Bell } from '@element-plus/icons-vue'
import { getNotifications, getUnreadNotificationCount, markNotificationRead, markAllNotificationsRead } from '@/api/system'
import { useUserStore } from '@/stores/user'
import { ElMessage } from 'element-plus'

const router = useRouter()
const userStore = useUserStore()
const unreadCount = ref(0)
const notifications = ref([])
let timer

async function refresh() {
  try {
    const r = await getUnreadNotificationCount()
    unreadCount.value = Number(r.data ?? 0)
  } catch (e) {}
}

async function load() {
  try {
    const r = await getNotifications({ current: 1, size: 5, unreadOnly: true })
    notifications.value = r.data?.records || []
  } catch (e) {
    ElMessage.error('获取通知失败')
  }
}

function onVisible(v) {
  if (v) load()
}

async function readOne(id) {
  await markNotificationRead(id)
  notifications.value = notifications.value.filter(x => x.id !== id)
  unreadCount.value = Math.max(0, unreadCount.value - 1)
}

async function readAll() {
  await markAllNotificationsRead()
  notifications.value = []
  unreadCount.value = 0
}

async function handleClick(item) {
  // 跳转依据是 businessId，不是 type。
  // 后端 sys_notification 的 business_id 统一指向工单 ID（NotificationService.create 的
  // 8 处调用全部传 order.getId()），而 type 的命名并不统一：
  // WORKORDER_REPLY / WORKORDER_CUSTOMER_MSG 带前缀，sla_overdue 是小写，
  // ASSIGNED / TRANSFERRED / REOPENED / RESOLVED 完全没有前缀。
  // 旧实现只认 type.startsWith('WORKORDER')，导致后 5 类通知「点了只标已读、不跳转」。
  const businessId = item.businessId
  if (businessId != null && String(businessId) !== '') {
    // 按角色分流：客户端没有 /workorder 权限（守卫会打回列表），走自己的工单详情页
    router.push(userStore.isCustomer ? `/customer/tickets/${businessId}` : `/workorder/${businessId}`)
  }
  // 先导航、后标记已读：标记已读是次要动作，接口失败不应阻断跳转（旧实现 await 在前）
  try {
    await readOne(item.id)
  } catch (e) {
    // 标记失败静默：下次打开下拉会重新拉取，不影响本次跳转
  }
}

onMounted(() => {
  refresh()
  timer = setInterval(refresh, 30000)
})

onUnmounted(() => clearInterval(timer))
</script>

<style scoped>
.bell {
  display: inline-flex;
  align-items: center;
  cursor: pointer;
  font-size: 20px;
  color: var(--app-text-sub);
  transition: color .18s ease;
}

.bell:hover {
  color: var(--app-primary);
}

.notification-menu {
  width: 320px;
}

.notification-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border-bottom: 1px solid var(--app-border);
  font-size: 13px;
  font-weight: 600;
  color: var(--app-text);
}

.notification-item {
  white-space: normal;
  height: auto;
  line-height: 1.5;
  padding: 10px 14px;
}

.notification-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.notification-text {
  flex: 1;
  word-break: break-word;
}
</style>
