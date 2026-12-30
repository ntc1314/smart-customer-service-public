import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { loginApi, logoutApi, getUserInfo } from '@/api/auth'

// localStorage 里的 userInfo 可能被外部写坏（非法 JSON、字符串 "undefined" / "null" 等）。
// 直接 JSON.parse 会抛 SyntaxError，而路由守卫只在「同时有 token」时才做解析与清理；
// 若没有 token，守卫会因 hasValidSession=false 直接跳登录、把脏值留在原处，
// 脏值随后在 store 初始化时爆炸 → 登录页也白屏（现象：怎么刷新都是空白页）。
// 这里统一兜底：拿不到合法对象就清掉本地会话并按未登录处理。
function readStoredUserInfo() {
  const raw = localStorage.getItem('userInfo')
  if (!raw || raw === 'null' || raw === 'undefined') return null
  try {
    return JSON.parse(raw)
  } catch (e) {
    localStorage.removeItem('userInfo')
    localStorage.removeItem('token')
    localStorage.removeItem('role')
    return null
  }
}

export const useUserStore = defineStore('user', () => {
  const token = ref(localStorage.getItem('token') || '')
  const userInfo = ref(readStoredUserInfo())
  const role = ref(localStorage.getItem('role') || '')

  const isLoggedIn = computed(() => !!token.value)
  const isAdmin = computed(() => role.value === 'ADMIN')
  const isStaff = computed(() => role.value === 'STAFF')
  const isCustomer = computed(() => role.value === 'CUSTOMER')

  // 设置Token
  function setToken(newToken) {
    token.value = newToken
    localStorage.setItem('token', newToken)
  }

  // 设置用户信息
  function setUserInfo(info) {
    const normalized = {
      ...info,
      id: info.id ?? info.userId,
      userId: info.userId ?? info.id,
      role: String(info.role || '').toUpperCase()
    }
    userInfo.value = normalized
    role.value = normalized.role
    localStorage.setItem('userInfo', JSON.stringify(normalized))
    localStorage.setItem('role', normalized.role)
  }

  // 登录
  async function login(username, password) {
    try {
      const res = await loginApi({ username, password })
      const data = res.data
      setToken(data.token)
      setUserInfo({
        userId: data.userId,
        username: data.username,
        realName: data.realName,
        role: data.role
      })
      return data
    } catch (error) {
      throw error
    }
  }

  // 获取用户信息
  async function fetchUserInfo() {
    try {
      const res = await getUserInfo()
      setUserInfo(res.data)
      return res.data
    } catch (error) {
      throw error
    }
  }

  // 退出登录
  function logout() {
    // 登出是本地状态清理优先；接口失败不应阻止跳转，也不产生未处理 Promise 异常。
    logoutApi().catch(() => {})
    token.value = ''
    userInfo.value = null
    role.value = ''
    localStorage.removeItem('token')
    localStorage.removeItem('userInfo')
    localStorage.removeItem('role')
  }

  return {
    token,
    userInfo,
    role,
    isLoggedIn,
    isAdmin,
    isStaff,
    isCustomer,
    setToken,
    setUserInfo,
    login,
    fetchUserInfo,
    logout
  }
})
