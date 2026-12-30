import request from './request'

function pageParams(params = {}) {
  const { page, pageSize, status, priority, dateRange, ...rest } = params
  return { ...rest, current: page ?? params.current, size: pageSize ?? params.size, status: status?.toLowerCase(), priority: priority?.toLowerCase() }
}
function viewWorkOrder(order) {
  return { ...order, title: order.title || order.description, assignedTo: order.handler, createdAt: order.createTime, status: order.status?.toUpperCase(), priority: order.priority?.toUpperCase() }
}
function workOrderData(data = {}) {
  const { sessionId, status, priority, assignedTo, ...rest } = data
  return { ...rest, relatedChatId: rest.relatedChatId || sessionId, handler: rest.handler || assignedTo, status: status?.toLowerCase(), priority: priority?.toLowerCase() }
}

export const getWorkOrderList = (params) => request({ url: '/workorder', method: 'get', params: pageParams(params) }).then(res => ({ ...res, data: { ...res.data, records: (res.data?.records || []).map(viewWorkOrder) } }))
export const getWorkOrderDetail = (id) => request({ url: `/workorder/${id}`, method: 'get' }).then(res => ({ ...res, data: viewWorkOrder(res.data) }))
export const createWorkOrder = (data) => request({ url: '/workorder', method: 'post', data: workOrderData(data) })
export const updateWorkOrder = (id, data) => request({ url: `/workorder/${id}`, method: 'put', data: workOrderData(data) })
export const assignWorkOrder = (id, handler, operator) => request({ url: `/workorder/${id}/assign`, method: 'put', data: { handler, operator } })
export const claimWorkOrder = (id, operator) => request({ url: `/workorder/${id}/claim`, method: 'put', data: { operator } })
export const updateWorkOrderStatus = (id, newStatus, operator, remark) => request({ url: `/workorder/${id}/status`, method: 'put', data: { newStatus: newStatus?.toLowerCase(), operator, remark } })
export const getWorkOrderStats = (params) => request({ url: '/workorder/stats', method: 'get', params })
export const getWorkOrderLogs = (id) => request({ url: '/workorder/log/order/' + id, method: 'get' })


export const addWorkOrderLog = (data) => request({ url: '/workorder/log', method: 'post', data })
export const getWorkOrderMessages = (id) => request({ url: `/workorder/${id}/messages`, method: 'get' }).then(res => res.data || [])
export const postWorkOrderMessage = (id, data) => request({ url: `/workorder/${id}/message`, method: 'post', data })
export const transferWorkorder = (id, data) => request({ url: '/workorder/' + id + '/transfer', method: 'put', data })
export const reopenWorkorder = (id, data) => request({ url: '/workorder/' + id + '/reopen', method: 'put', data })
export const closeWorkorder = (id, data = {}) => request({ url: '/workorder/' + id + '/close', method: 'put', data })
