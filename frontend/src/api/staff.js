import request from './request'

function pageParams(params = {}) {
  const { page, pageSize, status, ...rest } = params
  return { ...rest, current: page ?? params.current, size: pageSize ?? params.size }
}
function viewStaff(staff) {
  return { ...staff, name: staff.realName, employeeNo: staff.username, online: staff.onlineStatus === 'online', createdAt: staff.createTime, status: staff.status === 1 ? 'ACTIVE' : 'DISABLED' }
}
function staffData(data = {}) {
  const { name, employeeNo, role, password, status, ...rest } = data
  return { ...rest, realName: name, username: employeeNo, status: status === 'ACTIVE' ? 1 : status === 'DISABLED' ? 0 : undefined }
}
function normalizeRole(role) {
  const value = String(role || 'STAFF').trim().toLowerCase()
  return ['admin', 'staff'].includes(value) ? value : 'staff'
}

export const getStaffList = (params) => request({ url: '/staff', method: 'get', params: pageParams(params) }).then(res => ({ ...res, data: { ...res.data, records: (res.data?.records || []).map(viewStaff) } }))
export const getStaffDetail = (id) => request({ url: `/staff/${id}`, method: 'get' }).then(res => ({ ...res, data: viewStaff(res.data) }))
export const getStaffByUserId = (userId) => request({ url: `/staff/user/${userId}`, method: 'get' }).then(res => ({ ...res, data: viewStaff(res.data || {}) }))
export const updateOnlineStatus = (id, onlineStatus) => request({ url: `/staff/${id}/online-status`, method: 'put', params: { onlineStatus } })
/** 自动接单开关：true-开启系统自动分配；false-仅手动从队列接待 */
export const updateAutoAccept = (id, autoAccept) => request({ url: `/staff/${id}/auto-accept`, method: 'put', params: { autoAccept } })
/** 心跳上报：只刷新 last_heartbeat，不改 online_status，供后端判定客服是否真实在线。 */
export const heartbeat = (id) => request({ url: `/staff/${id}/heartbeat`, method: 'post' })
export const createStaff = async (data) => {
  const role = normalizeRole(data.role)
  const userResult = await request({
    url: '/auth/users',
    method: 'post',
    data: { username: data.employeeNo, password: data.password, realName: data.name, phone: data.phone, email: data.email, role, status: 1 }
  })
  // 管理员账号不属于客服档案；客服账号才需要创建 staff 记录。
  if (role !== 'staff') return userResult
  try {
    return await request({ url: '/staff', method: 'post', data: { ...staffData(data), userId: userResult.data?.id } })
  } catch (e) {
    // 补偿：档案创建失败时回删刚建的 sys_user，避免留下"能登录但无档案"的半成品账号
    const userId = userResult.data?.id
    if (userId) {
      request({ url: `/auth/users/${userId}`, method: 'delete' }).catch(() => {})
    }
    throw e
  }
}
export const updateStaff = (id, data) => request({ url: `/staff/${id}`, method: 'put', data: staffData(data) })
export const toggleStaffStatus = (id, status) => request({ url: `/staff/${id}/status`, method: 'put', params: { status: status === 'ACTIVE' ? 1 : 0 } })
/** 管理员重置客服登录密码（方案B：后端生成临时密码并返回明文）。userId 即 sys_user.id。 */
export const resetStaffPassword = (userId) => request({ url: `/auth/users/${userId}/password/reset`, method: 'put' })
export const getStaffPerformance = (params) => request({ url: '/staff/performance/stats', method: 'get', params })
export const exportStaffPerformance = (params) => request({ url: '/staff/performance/export', method: 'get', params })
export const getOnlineStaff = () => request({ url: '/staff/available', method: 'get' }).then(res => ({ ...res, data: (res.data || []).map(viewStaff) }))
