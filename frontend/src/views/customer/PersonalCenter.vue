<template>
  <div class="personal-center">
    <el-card>
      <template #header>
        <span>个人中心</span>
      </template>
      <el-form :model="profile" label-width="100px" class="profile">
        <el-form-item label="用户名">
          <el-input v-model="profile.username" disabled />
        </el-form-item>
        <el-form-item label="真实姓名">
          <el-input v-model="profile.realName" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="profile.phone" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="profile.email" />
        </el-form-item>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </el-form>
    </el-card>

    <el-card class="history">
      <template #header>
        <span>历史会话</span>
      </template>
      <el-table :data="sessions" border empty-text="暂无会话记录">
        <el-table-column prop="sessionId" label="会话编号" />
        <el-table-column label="状态">
          <template #default="{ row }">{{ statusLabel(row.status) }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" />
      </el-table>
    </el-card>

    <el-card class="history">
      <template #header>
        <span>工单历史</span>
      </template>
      <el-table :data="tickets" border empty-text="暂无工单记录">
        <el-table-column prop="orderNo" label="工单编号" />
        <el-table-column label="状态">
          <template #default="{ row }">{{ statusLabel(row.status) }}</template>
        </el-table-column>
        <el-table-column prop="description" label="问题描述" />
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import { getCustomerSessions, getCustomerWorkOrders, updateCustomer } from '@/api/customer'

const profile = reactive({ id: null, username: '', realName: '', phone: '', email: '' })
const sessions = ref([])
const tickets = ref([])
const saving = ref(false)

const id = () => {
  const info = JSON.parse(localStorage.getItem('userInfo') || '{}')
  return profile.id || info.id || info.userId
}

const statusLabel = (value) => ({
  waiting: '等待中',
  active: '进行中',
  closed: '已结束',
  pending: '待处理',
  processing: '处理中',
  transferred: '已转派',
  resolved: '已解决'
}[String(value || '').toLowerCase()] || value || '-')

async function load() {
  try {
    const u = await request.get('/auth/user-info')
    Object.assign(profile, u.data || {})
    const customerId = id()
    if (!customerId) throw Error('客户身份不存在')

    const [s, t] = await Promise.allSettled([
      getCustomerSessions(customerId),
      getCustomerWorkOrders(customerId)
    ])
    if (s.status === 'fulfilled') {
      sessions.value = Array.isArray(s.value.data) ? s.value.data : []
    } else {
      ElMessage.error('历史会话加载失败')
    }
    if (t.status === 'fulfilled') {
      tickets.value = Array.isArray(t.value.data) ? t.value.data : (t.value.data?.records || [])
    } else {
      ElMessage.error('历史工单加载失败')
    }
  } catch (error) {
    ElMessage.error(error.message || '个人资料加载失败')
  }
}

async function save() {
  saving.value = true
  try {
    await request.put(`/auth/users/${profile.id}`, {
      realName: profile.realName,
      phone: profile.phone,
      email: profile.email
    })
    await updateCustomer(profile.id, {
      name: profile.realName,
      phone: profile.phone,
      email: profile.email
    })
    ElMessage.success('资料已保存')
  } catch (error) {
    ElMessage.error(error.message || '资料保存失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.personal-center {
  max-width: 1180px;
  margin: auto;
}

.profile {
  max-width: 520px;
}

.history {
  margin-top: 16px;
}
</style>
