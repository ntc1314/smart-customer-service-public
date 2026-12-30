import request from './request'

/* ===== 客服排班（#10）===== */
export const getSchedules = (params) => request({ url: '/staff/schedules', method: 'get', params })
export const createSchedule = (data) => request({ url: '/staff/schedules', method: 'post', data })
export const deleteSchedule = (id) => request({ url: `/staff/schedules/${id}`, method: 'delete' })
/** 当前服务状态（客户侧也用于展示营业时间） */
export const getServiceTime = () => request({ url: '/chat/service-time', method: 'get' })

/* ===== 下班留言（2026-09-30 界面已停用）=====
 * 管理端「排班与留言」页的留言 tab 与客户端入口均已移除，
 * 以下三个封装函数当前**无任何页面引用**。
 * 后端 /chat/offline-message 接口与 offline_message 表保留，便于需要时恢复。 */
export const getOfflineMessages = (params) => request({ url: '/chat/offline-message', method: 'get', params })
export const handleOfflineMessage = (id, remark) => request({ url: `/chat/offline-message/${id}/handle`, method: 'put', data: { remark } })
export const submitOfflineMessage = (data) => request({ url: '/chat/offline-message', method: 'post', data })
