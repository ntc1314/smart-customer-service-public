import request from './request'

/**
 * I7 绩效实时看板 HTTP 接口。
 * 进入看板页时拉首屏快照，后续实时更新由 WebSocket（PERFORMANCE_DASHBOARD 事件）每 30s 推送。
 * 路径对应后端 PerformanceDashboardController：@RequestMapping("/chat/performance") + @GetMapping("/dashboard")
 */
export const getPerformanceDashboard = () => request({ url: '/chat/performance/dashboard', method: 'get' })
