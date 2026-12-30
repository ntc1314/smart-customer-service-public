import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'

let redirectingForUnauthorized = false

function handleUnauthorized() {
  // 退出登录会先清理本地 Token；此时并发请求或退出接口返回 401
  // 只代表请求已失效，不应再次弹出“登录已过期”。
  if (!localStorage.getItem('token')) {
    return
  }

  if (!redirectingForUnauthorized) {
    redirectingForUnauthorized = true
    ElMessage.error('登录已过期，请重新登录')
  }

  localStorage.removeItem('token')
  localStorage.removeItem('userInfo')
  localStorage.removeItem('role')

  const resetRedirectFlag = () => {
    window.setTimeout(() => {
      redirectingForUnauthorized = false
    }, 300)
  }

  if (router.currentRoute.value.path !== '/login') {
    router.push('/login').finally(resetRedirectFlag)
  } else {
    resetRedirectFlag()
  }
}

// 创建 Axios 实例
const request = axios.create({
  baseURL: '/api',
  timeout: 30000,
  headers: {
    'Content-Type': 'application/json'
  }
})

// 请求拦截器
request.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('token')
    if (token) {
      config.headers['Authorization'] = `Bearer ${token}`
    }
    return config
  },
  (error) => {
    console.error('请求错误:', error)
    return Promise.reject(error)
  }
)

// 响应拦截器
request.interceptors.response.use(
  (response) => {
    const res = response.data
    // 如果后端返回的 code 不是 200/0，则视为错误
    if (res.code !== undefined && res.code !== 200 && res.code !== 0) {
      // Token 过期或无效
      if (res.code === 401) {
        handleUnauthorized()
      } else {
        ElMessage.error(res.message || '请求失败')
      }
      return Promise.reject(new Error(res.message || '请求失败'))
    }
    return res
  },
  (error) => {
    if (error.response) {
      const { status, data } = error.response
      // 登录接口的 401 是"用户名或密码错误"，不是会话过期，不能触发跳转
      const isLoginRequest = error.config?.url?.includes('/auth/login')
      // 登出请求失败或登出后的并发请求，不应制造“登录已过期”提示
      const isLogoutRequest = error.config?.url?.includes('/auth/logout')
      switch (status) {
        case 401:
          if (isLoginRequest) {
            ElMessage.error(data?.message || '用户名或密码错误')
          } else if (!isLogoutRequest) {
            handleUnauthorized()
          }
          break
        case 403:
          ElMessage.error('没有权限访问')
          break
        case 404:
          ElMessage.error('请求的资源不存在')
          break
        case 423:
          ElMessage.error(data?.message || '账号已被锁定，请稍后再试')
          break
        case 500:
          ElMessage.error('服务器内部错误')
          break
        default:
          ElMessage.error(data?.message || `请求失败 (${status})`)
      }
    } else if (error.code === 'ECONNABORTED') {
      ElMessage.error('请求超时')
    } else {
      ElMessage.error('网络连接失败')
    }
    return Promise.reject(error)
  }
)

export default request
