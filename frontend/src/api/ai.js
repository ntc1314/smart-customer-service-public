import request from './request'

function pageParams(params = {}) {
  const { page, pageSize, ...rest } = params
  return { ...rest, current: page ?? params.current, size: pageSize ?? params.size }
}
function viewKnowledge(item) {
  return { ...item, title: item.question, keywords: item.keywords ? item.keywords.split(',').map(value => value.trim()).filter(Boolean) : [], status: item.status === 1 ? 'ENABLED' : 'DISABLED', updatedAt: item.updateTime }
}
function knowledgeData(data = {}) {
  const { title, keywords, status, ...rest } = data
  return { ...rest, question: rest.question || title, keywords: Array.isArray(keywords) ? keywords.join(',') : keywords, status: status === 'ENABLED' ? 1 : status === 'DISABLED' ? 0 : status }
}

export const getKnowledgeCategories = () => request({ url: '/ai/knowledge/categories', method: 'get' })
export const getKnowledgeList = (params) => request({ url: '/ai/knowledge', method: 'get', params: pageParams(params) }).then(res => ({ ...res, data: { ...res.data, records: (res.data?.records || []).map(viewKnowledge) } }))
export const getKnowledgeDetail = (id) => request({ url: `/ai/knowledge/${id}`, method: 'get' }).then(res => ({ ...res, data: viewKnowledge(res.data) }))
export const createKnowledge = (data) => request({ url: '/ai/knowledge', method: 'post', data: knowledgeData(data) })
export const updateKnowledge = (id, data) => request({ url: `/ai/knowledge/${id}`, method: 'put', data: knowledgeData(data) })
export const deleteKnowledge = (id) => request({ url: `/ai/knowledge/${id}`, method: 'delete' })
export const importKnowledge = (data) => request({ url: '/ai/knowledge/batch-import', method: 'post', data: data.map(knowledgeData) })
export const exportKnowledge = (params) => request({ url: '/ai/knowledge/export', method: 'get', params })
export const testAiChat = (data) => request({ url: '/ai/chat', method: 'post', data: { sessionId: data.sessionId || 'knowledge-test', message: data.message || data.question } })
export const getAiStats = (params) => request({ url: '/ai/stats', method: 'get', params })

// ===== 知识审核流与版本管理 =====
/** 提交审核：草稿 → 待审核 */
export const submitKnowledgeReview = (id) => request({ url: `/ai/knowledge/${id}/submit-review`, method: 'post' })
/** 审核通过：待审核 → 已发布（版本 +1） */
export const approveKnowledge = (id) => request({ url: `/ai/knowledge/${id}/approve`, method: 'post' })
/** 审核驳回：待审核 → 草稿（带原因） */
export const rejectKnowledge = (id, remark) => request({ url: `/ai/knowledge/${id}/reject`, method: 'post', data: { remark } })
/** 版本历史 */
export const getKnowledgeVersions = (id) => request({ url: `/ai/knowledge/${id}/versions`, method: 'get' })
/** 回滚到指定版本 */
export const rollbackKnowledge = (id, version) => request({ url: `/ai/knowledge/${id}/rollback/${version}`, method: 'post' })

// ===== 管理员 AI 设置 =====
export const getAiConfig = () => request({ url: '/ai/config', method: 'get' })
export const updateAiConfig = (data) => request({ url: '/ai/config', method: 'put', data })
export const testAiConfig = () => request({ url: '/ai/config/test', method: 'post' })
// 用当前生效的 base-url + api-key 拉取服务商模型列表（OpenAI 兼容 /v1/models）
export const fetchAiModels = () => request({ url: '/ai/config/fetch-models', method: 'post' }).then(res => res.data || [])
// 只读摘要：当前用哪个模型，全体登录用户可读（客户聊天页展示用）
export const getAiConfigSummary = () => request({ url: '/ai/config/summary', method: 'get' })
// 显式清空某一项的哨兵值。空字符串仍表示"不修改"，避免一次普通保存就把密钥抹掉
export const AI_CONFIG_CLEAR = '__CLEAR__'
export const getSourceStats = (params) => request({ url: '/ai/intent/source-stats', method: 'get', params })
export const getIntentRecords = (params) => request({ url: '/ai/intent/records', method: 'get', params: pageParams(params) })
export const getUnknownQuestions = (params) => request({ url: '/ai/intent/unknown-questions', method: 'get', params: pageParams(params) })
