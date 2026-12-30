<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <h2>找回密码</h2>
      <p class="hint">请使用注册时的手机号和邮箱验证身份</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="用户名" prop="username"><el-input v-model="form.username" autocomplete="username" /></el-form-item>
        <el-form-item label="手机号" prop="phone"><el-input v-model="form.phone" autocomplete="tel" /></el-form-item>
        <el-form-item label="邮箱" prop="email">
          <EmailInput v-model="form.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword"><el-input v-model="form.newPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword"><el-input v-model="form.confirmPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="验证码" prop="verifyCode">
          <div class="verify-row">
            <el-input v-model="form.verifyCode" placeholder="请输入验证码" maxlength="6" style="flex: 1" />
            <el-button
              :disabled="countdown > 0 || sending"
              :loading="sending"
              @click="sendCode"
            >
              {{ countdown > 0 ? `${countdown}s 后重发` : '发送验证码' }}
            </el-button>
          </div>
        </el-form-item>
        <el-button type="primary" class="submit" :loading="loading" @click="submit">重置密码</el-button>
      </el-form>
      <el-link type="primary" :underline="false" @click="router.push('/login')">返回登录</el-link>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { forgotPassword, sendForgotPasswordCode } from '@/api/auth'
import EmailInput from '@/components/EmailInput.vue'

const router = useRouter()
const formRef = ref(null)
const loading = ref(false)
const sending = ref(false)
const countdown = ref(0)
let countdownTimer = null

const form = reactive({ username: '', phone: '', email: '', newPassword: '', confirmPassword: '', verifyCode: '' })

function startCountdown(seconds) {
  countdown.value = seconds
  countdownTimer && clearInterval(countdownTimer)
  countdownTimer = setInterval(() => {
    countdown.value--
    if (countdown.value <= 0) {
      clearInterval(countdownTimer)
      countdownTimer = null
    }
  }, 1000)
}

async function sendCode() {
  const valid = await formRef.value?.validateField(['username', 'phone', 'email']).catch(() => false)
  if (!valid) return
  sending.value = true
  try {
    const res = await sendForgotPasswordCode({
      username: form.username,
      phone: form.phone,
      email: form.email
    })
    const mockCode = res.data?.mockCode
    if (mockCode) {
      form.verifyCode = String(mockCode)
      ElMessage.success(`演示环境模拟验证码已自动填充：${mockCode}`)
    } else {
      ElMessage.success(res.message || '验证码已发送')
    }
    startCountdown(res.data?.expireSeconds || 60)
  } catch (error) {
    ElMessage.error(error.message || '验证码发送失败')
  } finally {
    sending.value = false
  }
}

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  phone: [{ required: true, message: '请输入手机号', trigger: 'blur' }],
  email: [{ required: true, message: '请输入邮箱', trigger: 'blur' }, { type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  newPassword: [{ required: true, message: '请输入新密码', trigger: 'blur' }, { min: 6, max: 64, message: '密码至少6位', trigger: 'blur' }],
  confirmPassword: [{ required: true, message: '请确认新密码', trigger: 'blur' }, { validator: (_, value, done) => value === form.newPassword ? done() : done(new Error('两次密码不一致')), trigger: 'blur' }],
  verifyCode: [{ required: true, message: '请输入验证码', trigger: 'blur' }]
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    await forgotPassword({
      username: form.username,
      phone: form.phone,
      email: form.email,
      newPassword: form.newPassword,
      verifyCode: form.verifyCode
    })
    ElMessage.success('密码已重置，请登录')
    router.push('/login')
  } catch (error) {
    ElMessage.error(error.message || '密码重置失败')
  } finally { loading.value = false }
}
</script>

<style scoped>
.auth-page { min-height: 100vh; display: flex; align-items: center; justify-content: center; background: var(--app-bg); padding: 24px; }
.auth-card { width: min(440px, 100%); }
.auth-card h2 { margin: 0 0 8px; text-align: center; font-size: var(--app-fs-h1); font-weight: 600; color: var(--app-text); letter-spacing: -0.2px; }
.hint { color: var(--app-text-mute); text-align: center; margin: 0 0 20px; font-size: var(--app-fs-sm); }
.submit { width: 100%; margin-bottom: 16px; }
.verify-row { display: flex; gap: 12px; align-items: center; }
</style>
