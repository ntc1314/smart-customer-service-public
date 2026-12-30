import request from './request'

// 登录
export function loginApi(data) {
  return request({
    url: '/auth/login',
    method: 'post',
    data
  })
}

// 退出登录
export function logoutApi() {
  return request({
    url: '/auth/logout',
    method: 'post'
  })
}

// 获取当前用户信息
export function getUserInfo() {
  return request({
    url: '/auth/user-info',
    method: 'get'
  })
}

// 刷新Token
export function refreshToken() {
  return request({
    url: '/auth/refresh',
    method: 'post'
  })
}

export function changePassword(userId, data) {
  return request({ url: `/auth/users/${userId}/password`, method: 'put', data })
}

export function getUserById(userId) {
  return request({ url: `/auth/users/${userId}`, method: 'get' })
}

export function forgotPassword(data) {
  return request({ url: '/auth/forgot-password', method: 'post', data })
}

// 发送找回密码模拟验证码
export function sendForgotPasswordCode(data) {
  return request({ url: '/auth/forgot-password/code', method: 'post', data })
}
