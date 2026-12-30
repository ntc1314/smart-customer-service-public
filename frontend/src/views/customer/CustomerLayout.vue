<template>
  <div class="customer-layout tex-rich">
    <el-container>
      <!-- 顶部导航：品牌标识 + 功能菜单 + 当前账号 + 退出 -->
      <el-header class="customer-header glass-surface">
        <div class="header-left">
          <span class="brand-logo">
            <el-icon :size="18"><Headset /></el-icon>
          </span>
          <h2>智能客服系统</h2>
        </div>

        <div class="header-right">
          <!-- :ellipsis="false" 关闭自动折叠，保证四个入口始终可见 -->
          <el-menu mode="horizontal" :ellipsis="false" router class="nav-menu" :default-active="activeMenu">
            <el-menu-item index="/customer/chat">在线咨询</el-menu-item>
            <el-menu-item index="/customer/tickets">我的工单</el-menu-item>
            <el-menu-item index="/customer/center">个人中心</el-menu-item>
            <el-menu-item index="/customer/security">修改密码</el-menu-item>
          </el-menu>

          <!-- 当前登录客户信息 -->
          <NotificationBell />
          <div class="user-chip">
            <el-avatar :size="24" class="user-chip-avatar">{{ userAvatar }}</el-avatar>
            <span class="user-chip-name">{{ displayName }}</span>
          </div>

          <el-button type="danger" text :icon="SwitchButton" @click="handleLogout">退出</el-button>
        </div>
      </el-header>

      <el-main class="customer-main">
        <router-view />
      </el-main>
    </el-container>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { Headset, SwitchButton } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import NotificationBell from '@/components/NotificationBell.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

// 高亮当前所在导航项
const activeMenu = computed(() => route.path)

// 优先展示真实姓名，缺失时回退到用户名
const displayName = computed(() => userStore.userInfo?.realName || userStore.userInfo?.username || '客户')

// 头像取名称首字符
const userAvatar = computed(() => displayName.value.charAt(0).toUpperCase())

const handleLogout = () => {
  ElMessageBox.confirm('确认退出登录？', '提示', {
    type: 'warning'
  }).then(() => {
    userStore.logout()
    router.push('/login')
  }).catch(() => {})
}
</script>

<style scoped>
.customer-layout {
  min-height: 100vh;
  position: relative;
  background:
    radial-gradient(720px 380px at 8% 0%, rgba(37, 99, 235, .12), transparent 68%),
    radial-gradient(620px 360px at 96% 22%, rgba(8, 145, 178, .10), transparent 66%),
    var(--app-bg);
}

/* 顶部导航：与管理端共用磨砂层，页面内容保持实体白底以确保可读性 */
.customer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--app-border);
  padding: 0 24px;
  height: 60px;
  box-shadow: 0 1px 0 rgba(37, 99, 235, .04), 0 8px 24px rgba(42, 71, 110, .05);
  position: relative;
  z-index: 2;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

/* 品牌标识：与登录页、管理端 logo 使用同款渐变，保持视觉统一 */
.brand-logo {
  width: 34px;
  height: 34px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 9px;
  color: #fff;
  background: var(--app-primary);
  box-shadow: 0 2px 8px rgba(37, 99, 235, 0.22);
}

.header-left h2 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.5px;
  color: var(--app-text);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

/* 横向菜单：去掉默认底色与下边框，改用主色下划线指示当前页 */
.nav-menu {
  background: transparent;
  border-bottom: none;
}

.nav-menu :deep(.el-menu-item) {
  height: 60px;
  line-height: 60px;
  border-bottom: 2px solid transparent;
  transition: color 0.2s ease, border-color 0.2s ease;
}

.nav-menu :deep(.el-menu-item:hover) {
  background: transparent;
  color: var(--app-text);
}

.nav-menu :deep(.el-menu-item.is-active) {
  background: transparent;
  border-bottom-color: var(--app-primary);
  font-weight: 600;
}

/* 当前登录账号 */
.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px 12px 5px 6px;
  border-radius: 20px;
  background: var(--app-surface-2);
  border: 1px solid var(--app-border);
}

.user-chip-avatar {
  background: var(--app-primary);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
}

.user-chip-name {
  font-size: 13px;
  color: var(--app-text);
  max-width: 110px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 内容区氛围：与 .customer-layout 用同一套径向渐变，只把 alpha 略提一档，
   让内容区比外壳更"亮"一点，形成层次。
   注意 ::before / ::after 已被 theme.css 第 3 节占用（48px 网格 + 漂移光晕球），
   这里不再叠加新图层，避免同屏装饰层过多。 */
.customer-main {
  width: 100%;
  padding: 24px;
  max-width: 1200px;
  margin: 0 auto;
  position: relative;
  isolation: isolate;
  background:
    radial-gradient(660px 360px at 8% 0%, rgba(63, 133, 255, .14), transparent 68%),
    radial-gradient(560px 320px at 100% 12%, rgba(16, 175, 184, .12), transparent 68%),
    transparent;
}

/* 窄屏：隐藏系统全称与账号名，保证导航项不被挤压换行 */
@media (max-width: 820px) {
  .header-left h2,
  .user-chip-name {
    display: none;
  }
}
</style>
