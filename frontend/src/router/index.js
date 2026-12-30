import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/LoginView.vue'),
    meta: { requiresAuth: false }
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/login/RegisterView.vue'),
    meta: { requiresAuth: false }
  },
  {
    path: '/forgot-password',
    name: 'ForgotPassword',
    component: () => import('@/views/login/ForgotPasswordView.vue'),
    meta: { requiresAuth: false }
  },
  // 客户自助门户
  {
    path: '/customer',
    component: () => import('@/views/customer/CustomerLayout.vue'),
    redirect: '/customer/tickets',
    meta: { requiresAuth: true },
    children: [
      {
        path: 'chat',
        name: 'CustomerChat',
        component: () => import('@/views/customer/CustomerChat.vue'),
        meta: { title: '在线咨询' }
      },
      {
        path: 'tickets',
        name: 'MyTickets',
        component: () => import('@/views/customer/MyTickets.vue'),
        meta: { title: '我的工单' }
      },
      {
        path: 'tickets/new',
        name: 'CustomerTicketCreate',
        component: () => import('@/views/customer/CustomerTicketForm.vue'),
        meta: { title: '创建工单' }
      },
      {
        path: 'tickets/:id',
        name: 'CustomerTicketDetail',
        component: () => import('@/views/customer/CustomerTicketDetail.vue'),
        meta: { title: '工单详情' }
      },
      {
        path: 'center',
        name: 'PersonalCenter',
        component: () => import('@/views/customer/PersonalCenter.vue'),
        meta: { title: '个人中心' }
      },
      {
        path: 'security',
        name: 'CustomerSecurity',
        component: () => import('@/views/account/SecurityView.vue'),
        meta: { title: '账号安全' }
      }
    ]
  },
  {
    path: '/',
    component: () => import('@/views/layout/MainLayout.vue'),
    redirect: '/dashboard',
    meta: { requiresAuth: true },
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/DashboardView.vue'),
        meta: { title: '仪表盘', icon: 'DataAnalysis' }
      },
      // 客服管理（管理员）
      {
        path: 'staff/list',
        name: 'StaffList',
        component: () => import('@/views/staff/StaffList.vue'),
        meta: { title: '客服管理', icon: 'User', roles: ['ADMIN'] }
      },
      {
        path: 'staff/performance',
        name: 'StaffPerformance',
        component: () => import('@/views/staff/StaffPerformance.vue'),
        meta: { title: '绩效统计', icon: 'TrendCharts' }
      },
      // 工单管理
      {
        path: 'workorder/list',
        name: 'WorkOrderList',
        component: () => import('@/views/workorder/WorkOrderList.vue'),
        meta: { title: '工单管理', icon: 'Document' }
      },
      {
        path: 'workorder/:id',
        name: 'WorkOrderDetail',
        component: () => import('@/views/workorder/WorkOrderDetail.vue'),
        meta: { title: '工单详情', hidden: true }
      },
      // 客户管理（管理员）
      {
        path: 'customer/list',
        name: 'CustomerList',
        component: () => import('@/views/customer/CustomerList.vue'),
        meta: { title: '客户管理', icon: 'UserFilled', roles: ['ADMIN', 'STAFF'] }
      },
      // 聊天工作台（客服）
      {
        path: 'chat/workbench',
        name: 'ChatWorkbench',
        component: () => import('@/views/chat/ChatWorkbench.vue'),
        meta: { title: '工作台', icon: 'ChatDotRound', roles: ['STAFF'] }
      },
      {
        path: 'chat/history',
        name: 'ChatHistory',
        component: () => import('@/views/chat/ChatHistory.vue'),
        meta: { title: '历史对话', icon: 'ChatLineSquare' }
      },
      // 知识库管理（管理员）
      {
        path: 'ai/knowledge',
        name: 'KnowledgeBase',
        component: () => import('@/views/ai/KnowledgeBase.vue'),
        meta: { title: '知识库管理', icon: 'Notebook', roles: ['ADMIN', 'STAFF'] }
      },
      // AI 设置（管理员）
      {
        path: 'ai/settings',
        name: 'AiSettings',
        component: () => import('@/views/ai/AiSettings.vue'),
        meta: { title: 'AI 设置', icon: 'Cpu', roles: ['ADMIN'] }
      },
      // 系统管理（管理员）
      {
        path: 'system/config',
        name: 'SystemConfig',
        component: () => import('@/views/system/SystemConfig.vue'),
        meta: { title: '系统配置', icon: 'Setting', roles: ['ADMIN'] }
      },
      {
        path: 'system/quick-replies',
        name: 'QuickReplyManage',
        component: () => import('@/views/system/QuickReplyManage.vue'),
        meta: { title: '话术库', icon: 'ChatDotSquare', roles: ['ADMIN'] }
      },
      {
        path: 'ai/knowledge-gap',
        name: 'KnowledgeGap',
        component: () => import('@/views/ai/KnowledgeGap.vue'),
        meta: { title: '知识缺口待办', icon: 'Warning', roles: ['ADMIN'] }
      },
      {
        path: 'chat/quality',
        name: 'QualityInspection',
        component: () => import('@/views/chat/QualityInspection.vue'),
        meta: { title: '会话质检', icon: 'DocumentChecked', roles: ['ADMIN'] }
      },
      {
        path: 'report/operations',
        name: 'OperationsReport',
        component: () => import('@/views/report/OperationsReport.vue'),
        meta: { title: '运营报表', icon: 'DataAnalysis', roles: ['ADMIN'] }
      },
      {
        path: 'staff/schedule',
        name: 'StaffSchedule',
        component: () => import('@/views/staff/StaffSchedule.vue'),
        meta: { title: '排班管理', icon: 'Calendar', roles: ['ADMIN'] }
      },
      {
        path: 'system/monitor',
        name: 'SystemMonitor',
        component: () => import('@/views/system/Monitor.vue'),
        meta: { title: '系统监控', icon: 'Monitor', roles: ['ADMIN'] }
      },
      {
        path: 'account/security',
        name: 'AccountSecurity',
        component: () => import('@/views/account/SecurityView.vue'),
        meta: { title: '账号安全', hidden: true }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

// 路由守卫
router.beforeEach((to, from, next) => {
  const token = localStorage.getItem('token')
  const storedUser = localStorage.getItem('userInfo')
  const hasValidSession = !!token && !!storedUser && storedUser !== 'null' && storedUser !== 'undefined'

  if (to.meta.requiresAuth !== false && !hasValidSession) {
    next({ name: 'Login' })
    return
  }

  // localStorage 里的 userInfo 可能被外部写坏（非法 JSON），直接 JSON.parse 会抛异常并中断
  // beforeEach，导致整个应用白屏（代码评审报告 建议-12）。这里做兜底：解析失败即清理并按未登录处理。
  let userInfo = null
  if (hasValidSession) {
    try {
      userInfo = JSON.parse(storedUser)
    } catch (e) {
      console.warn('[Router] userInfo 解析失败，已清理损坏的本地会话:', e)
      localStorage.removeItem('userInfo')
      localStorage.removeItem('token')
      next({ name: 'Login' })
      return
    }
  }
  const role = String(userInfo?.role || '').toUpperCase()

  // 已登录用户访问登录页 → 按角色跳转
  if (to.name === 'Login' && hasValidSession) {
    if (role === 'CUSTOMER') {
      next({ name: 'MyTickets' })
    } else {
      next({ name: 'Dashboard' })
    }
    return
  }

  // 客户不能访问管理后台
  if (role === 'CUSTOMER' && to.path.startsWith('/') && !to.path.startsWith('/customer') && to.path !== '/') {
    next({ name: 'MyTickets' })
    return
  }

  // 路由角色权限校验（沿 to.matched 收集所有 meta.roles）
  const allowedRoles = []
  to.matched.forEach(match => {
    if (match.meta.roles && Array.isArray(match.meta.roles)) {
      allowedRoles.push(...match.meta.roles)
    }
  })

  if (allowedRoles.length > 0 && !allowedRoles.includes(role)) {
    if (role === 'CUSTOMER') {
      next({ name: 'MyTickets' })
    } else {
      next({ name: 'Dashboard' })
    }
    return
  }

  next()
})

export default router
