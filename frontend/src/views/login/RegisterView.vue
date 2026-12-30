<template>
  <div class="register-container">
    <el-card class="register-card">
      <div class="register-header">
        <h2>注册客户账号</h2>
        <p>注册后即可在线咨询并查看工单进度</p>
      </div>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
        <el-form-item label="用户名" prop="username"><el-input v-model="form.username" autocomplete="username" /></el-form-item>
        <el-form-item label="密码" prop="password"><el-input v-model="form.password" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword"><el-input v-model="form.confirmPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="姓名" prop="realName"><el-input v-model="form.realName" /></el-form-item>
        <el-form-item label="手机号" prop="phone"><el-input v-model="form.phone" /></el-form-item>
        <el-form-item label="邮箱" prop="email"><EmailInput v-model="form.email" /></el-form-item>
        <el-button type="primary" class="submit" :loading="loading" @click="submit">注册</el-button>
        <el-button class="submit" @click="router.push('/login')">返回登录</el-button>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { registerCustomer } from '@/api/customer'
import { useUserStore } from '@/stores/user'
import EmailInput from '@/components/EmailInput.vue'

const router = useRouter()
const userStore = useUserStore()
const formRef = ref(null)
const loading = ref(false)
const form = reactive({ username: '', password: '', confirmPassword: '', realName: '', phone: '', email: '' })
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }, { max: 20, message: '用户名长度不能超过 20 个字符', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }, { min: 6, max: 64, message: '密码至少6位', trigger: 'blur' }],
  confirmPassword: [{ required: true, message: '请确认密码', trigger: 'blur' }, { validator: (_, value, cb) => value === form.password ? cb() : cb(new Error('两次密码不一致')), trigger: 'blur' }],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  phone: [{ required: true, message: '请输入手机号', trigger: 'blur' }],
  email: [{ type: 'email', message: '请输入正确的邮箱', trigger: 'blur' }]
}
async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    await registerCustomer({ username: form.username, password: form.password, realName: form.realName, phone: form.phone, email: form.email })
    await userStore.login(form.username, form.password)
    ElMessage.success('注册成功')
    router.push('/customer/chat')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.register-container { min-height: 100vh; display: flex; align-items: center; justify-content: center; background: var(--app-bg); padding: 24px; }
.register-card { width: min(460px, 100%); }
.register-header { text-align: center; margin-bottom: 20px; }
.register-header h2 { margin: 0 0 8px; font-size: var(--app-fs-h1); font-weight: 600; color: var(--app-text); letter-spacing: -0.2px; }
.register-header p { margin: 0; color: var(--app-text-mute); font-size: var(--app-fs-sm); }
.submit { width: 100%; margin: 0 0 12px; }
</style>
