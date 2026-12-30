import request from './request'

function pageParams(params = {}) {
  const { page, pageSize, level, tag, ...rest } = params
  return { ...rest, current: page ?? params.current, size: pageSize ?? params.size }
}

export const getCustomerList = (params) => request({ url: '/customer', method: 'get', params: pageParams(params) })
export const getCustomerDetail = (id) => request({ url: `/customer/${id}`, method: 'get' })
export const createCustomer = (data) => request({ url: '/customer', method: 'post', data })
export const updateCustomer = (id, data) => request({ url: `/customer/${id}`, method: 'put', data })
export const deleteCustomer = (id) => request({ url: `/customer/${id}`, method: 'delete' })
/** 管理员重置客户登录密码（方案B：后端生成临时密码并返回明文）。userId 即 sys_user.id。 */
export const resetCustomerPassword = (userId) => request({ url: `/auth/users/${userId}/password/reset`, method: 'put' })
export const getCustomerTags = () => request({ url: '/customer/tags', method: 'get' })
export const getCustomerStats = (params) => request({ url: '/customer/stats', method: 'get', params })
export const registerCustomer = (data) => request({ url: '/auth/register', method: 'post', data })
export const createCustomerProfile = (data) => request({ url: '/customer', method: 'post', data })
export const getCustomerWorkOrders = (customerId) => request({ url: '/workorder/customer/' + customerId, method: 'get' })
export const getCustomerSessions = (customerId) => request({ url: '/chat/session/customer/' + customerId, method: 'get' })

/* ===== 客户服务全记录（360° 视图）===== */
/** 投诉记录：列表 / 代录 / 更新 */
export const getCustomerComplaints = (customerId) => request({ url: `/customer/${customerId}/complaints`, method: 'get' })
export const addCustomerComplaint = (customerId, data) => request({ url: `/customer/${customerId}/complaints`, method: 'post', data })
export const updateCustomerComplaint = (id, data) => request({ url: `/customer/complaints/${id}`, method: 'put', data })
/** 回访记录：列表 / 新建 / 更新 */
export const getCustomerFollowUps = (customerId) => request({ url: `/customer/${customerId}/follow-ups`, method: 'get' })
export const addCustomerFollowUp = (customerId, data) => request({ url: `/customer/${customerId}/follow-ups`, method: 'post', data })
export const updateCustomerFollowUp = (id, data) => request({ url: `/customer/follow-ups/${id}`, method: 'put', data })
/** 会话聊天记录（点开历史咨询看详情） */
export const getSessionMessages = (sessionId) => request({ url: `/chat/message/${sessionId}`, method: 'get' })
/** 工单详情（点开历史工单看详情） */
export const getWorkOrderDetail = (id) => request({ url: `/workorder/${id}`, method: 'get' })
