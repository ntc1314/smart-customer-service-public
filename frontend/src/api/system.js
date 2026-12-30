import request from './request'

// 系统配置 API
export const systemApi = {
  // 分页查询配置
  listConfigs(params) {
    return request.get('/auth/config', { params })
  },
  // 根据Key获取配置
  getConfigValue(configKey) {
    return request.get(`/auth/config/${configKey}`)
  },
  // 新增或更新配置
  saveConfig(data) {
    return request.post('/auth/config', data)
  },
  // 删除配置
  deleteConfig(id) {
    return request.delete(`/auth/config/${id}`)
  }
}

export default systemApi

export const getSystemHealth = () => request.get('/actuator/health')
export const getAvailableStaff = () => request.get('/staff/available')
// 只取排队中的人工会话：纯 AI 对话会话同样 status=waiting，但不能算排队客户
export const getWaitingSessions = () => request.get('/chat/session', { params: { status: 'waiting', type: 'human' } })

export const getNotifications = (params) => request.get('/workorder/notifications/list', { params })
export const getUnreadNotificationCount = () => request.get('/workorder/notifications/unread-count')
export const markNotificationRead = (id) => request.put('/workorder/notifications/' + id + '/read')
export const markAllNotificationsRead = () => request.put('/workorder/notifications/read-all')


