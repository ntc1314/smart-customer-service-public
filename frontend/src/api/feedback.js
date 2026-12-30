import request from './request'

// 客户满意度评价 API
export const feedbackApi = {
  // 提交评价
  submitFeedback(data) {
    return request.post('/chat/feedback', data)
  },
  // 根据会话ID查询评价
  getBySessionId(sessionId) {
    return request.get(`/chat/feedback/session/${sessionId}`)
  },
  // 根据客服ID查询评价
  getByStaffId(staffId) {
    return request.get(`/chat/feedback/staff/${staffId}`)
  },
  // 获取客服平均评分
  getAverageRating(staffId) {
    return request.get(`/chat/feedback/staff/${staffId}/avg-rating`)
  },
  // 分页查询评价
  listFeedbacks(params) {
    return request.get('/chat/feedback', { params })
  }
}

export default feedbackApi



