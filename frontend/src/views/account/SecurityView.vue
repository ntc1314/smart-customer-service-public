<template>
  <div class="security-page">
    <el-card>
      <template #header><span>修改密码</span></template>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" class="security-form">
        <el-form-item label="当前密码" prop="oldPassword"><el-input v-model="form.oldPassword" type="password" show-password autocomplete="current-password" /></el-form-item>
        <el-form-item label="新密码" prop="newPassword"><el-input v-model="form.newPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword"><el-input v-model="form.confirmPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item><el-button type="primary" :loading="loading" @click="submit">保存新密码</el-button></el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { changePassword } from '@/api/auth'

const formRef = ref(null)
const loading = ref(false)
const user = JSON.parse(localStorage.getItem('userInfo') || '{}')
const form = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const rules = {
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [{ required: true, message: '请输入新密码', trigger: 'blur' }, { min: 6, max: 64, message: '密码至少6位', trigger: 'blur' }],
  confirmPassword: [{ required: true, message: '请确认新密码', trigger: 'blur' }, { validator: (_, value, done) => value === form.newPassword ? done() : done(new Error('两次密码不一致')), trigger: 'blur' }]
}
async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid || !user.id) return
  loading.value = true
  try {
    await changePassword(user.id, { oldPassword: form.oldPassword, newPassword: form.newPassword })
    ElMessage.success('密码修改成功，请重新登录')
    localStorage.removeItem('token')
    localStorage.removeItem('userInfo')
    localStorage.removeItem('role')
    window.location.href = '/login'
  } catch (error) { ElMessage.error(error.message || '密码修改失败') }
  finally { loading.value = false }
}
</script>

<style scoped>
.security-page { max-width: 720px; margin: 0 auto; }
.security-form { max-width: 520px; }
</style>
