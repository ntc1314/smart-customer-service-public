<template>
  <div class="page-container">
    <!-- 搜索栏 -->
    <el-card class="search-card">
      <div class="search-bar">
        <el-input
          v-model="searchForm.keyword"
          placeholder="搜索姓名/工号"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="searchForm.status" placeholder="状态" clearable style="width: 120px">
          <el-option label="启用" value="ACTIVE" />
          <el-option label="禁用" value="DISABLED" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <div class="action-bar">
        <el-button type="primary" :icon="Plus" @click="openDialog('add')">新增客服</el-button>
      </div>
    </el-card>

    <!-- 表格 -->
    <el-card>
      <el-table :data="tableData" stripe v-loading="loading" style="width: 100%">
        <el-table-column label="ID" width="100">
          <template #default="{ row }">
            <el-tooltip :content="String(row.id ?? '')" placement="top">
              <span class="short-id">{{ shortId(row.id) }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="姓名" width="120" />
        <el-table-column prop="employeeNo" label="工号" width="120" />
        <el-table-column prop="phone" label="手机号" width="140" />
        <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'danger'" size="small">
              {{ row.status === 'ACTIVE' ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="online" label="在线状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.online ? 'success' : 'info'" size="small">
              {{ row.online ? '在线' : '离线' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="180" />
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openDialog('edit', row)">编辑</el-button>
            <el-button
              :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
              link
              size="small"
              @click="handleToggleStatus(row)"
            >
              {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
            </el-button>
            <el-button type="warning" link size="small" @click="openReset(row)">重置密码</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper">
        <el-pagination
          v-model:current-page="pagination.page"
          v-model:page-size="pagination.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="pagination.total"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="loadData"
          @current-change="loadData"
        />
      </div>
    </el-card>

    <!-- 新增/编辑对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogType === 'add' ? '新增客服' : '编辑客服'"
      width="500px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="80px">
        <el-form-item label="姓名" prop="name">
          <el-input v-model="form.name" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="工号" prop="employeeNo">
          <el-input v-model="form.employeeNo" placeholder="请输入工号" :disabled="dialogType === 'edit'" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="form.phone" placeholder="请输入手机号" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <EmailInput v-model="form.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="技能组" prop="skillGroup">
          <el-input v-model="form.skillGroup" placeholder="如：售后组、技术组" />
        </el-form-item>
        <el-form-item label="最大会话" prop="maxSessionCount">
          <el-input-number v-model="form.maxSessionCount" :min="1" :max="100" />
        </el-form-item>
        <el-form-item v-if="dialogType === 'add'" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" placeholder="请输入初始密码" show-password />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-select v-model="form.role" placeholder="请选择角色" style="width: 100%">
            <el-option label="客服" value="STAFF" />
            <el-option label="管理员" value="ADMIN" />
          </el-select>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 重置密码对话框（方案B：系统生成临时密码，用户下次登录强制改密） -->
    <el-dialog v-model="resetVisible" title="重置密码" width="440px" destroy-on-close>
      <el-alert
        v-if="!resetDone"
        type="warning"
        :closable="false"
        show-icon
        title="重置后系统将生成临时密码"
        description="原密码立即失效；用户首次用临时密码登录时，会被要求设置新密码。"
        style="margin-bottom: 16px"
      />
      <template v-else>
        <el-alert
          type="success"
          :closable="false"
          show-icon
          title="临时密码已生成"
          description="请立即通过安全渠道告知用户，该密码仅展示这一次。"
          style="margin-bottom: 16px"
        />
        <el-form label-width="80px">
          <el-form-item label="登录账号">
            <el-input :model-value="resetForm.username" readonly />
          </el-form-item>
          <el-form-item label="临时密码">
            <el-input :model-value="resetForm.tempPassword" readonly>
              <template #append>
                <el-button @click="copyTempPassword">复制</el-button>
              </template>
            </el-input>
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="resetVisible = false">关闭</el-button>
        <el-button v-if="!resetDone" type="warning" :loading="resetLoading" @click="handleResetPassword">
          {{ resetLoading ? '生成中...' : '确认重置并生成临时密码' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { Search, Refresh, Plus } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getStaffList, createStaff, updateStaff, toggleStaffStatus, resetStaffPassword } from '@/api/staff'
import EmailInput from '@/components/EmailInput.vue'

const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const dialogType = ref('add')
const formRef = ref(null)

// 重置密码相关（方案B：系统生成临时密码，无需管理员输入）
const resetVisible = ref(false)
const resetLoading = ref(false)
const resetDone = ref(false)
const resetForm = reactive({ userId: null, username: '', tempPassword: '' })

const searchForm = reactive({ keyword: '', status: '' })
const pagination = reactive({ page: 1, pageSize: 10, total: 0 })
const tableData = ref([])

function shortId(value) {
  const text = String(value ?? '')
  return text.length > 12 ? `...${text.slice(-8)}` : text
}

const form = reactive({
  name: '',
  employeeNo: '',
  phone: '',
  email: '',
  password: '',
  role: 'STAFF'
  ,skillGroup: '', maxSessionCount: 10
})

const formRules = {
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  employeeNo: [
    { required: true, message: '请输入工号', trigger: 'blur' },
    { max: 20, message: '工号即登录账号，长度不能超过 20 个字符', trigger: 'blur' }
  ],
  phone: [{ required: true, message: '请输入手机号', trigger: 'blur' }],
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '请输入正确的邮箱格式', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 6, max: 20, message: '初始密码即登录密码，长度 6 到 20 个字符', trigger: 'blur' }
  ],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }]
}

async function loadData() {
  loading.value = true
  try {
    const res = await getStaffList({
      page: pagination.page,
      pageSize: pagination.pageSize,
      ...searchForm
    })
    tableData.value = res.data?.records || res.data || []
    pagination.total = res.data?.total || 0
  } catch (e) {
    tableData.value = []
    pagination.total = 0
    ElMessage.error('获取客服列表失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pagination.page = 1
  loadData()
}

function handleReset() {
  searchForm.keyword = ''
  searchForm.status = ''
  handleSearch()
}

function openDialog(type, row = null) {
  dialogType.value = type
  // 先清掉上一次编辑灌进来的多余字段（id/userId/onlineStatus 等），
  // 否则"编辑后点新增"会把残留 id 一起提交，导致带主键插入报主键冲突
  Object.keys(form).forEach((key) => delete form[key])
  if (type === 'edit' && row) {
    Object.assign(form, { ...row, password: '' })
  } else {
    Object.assign(form, { name: '', employeeNo: '', phone: '', email: '', password: '', role: 'STAFF', skillGroup: '', maxSessionCount: 10 })
  }
  dialogVisible.value = true
}

async function handleSubmit() {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (dialogType.value === 'add') {
        await createStaff(form)
        ElMessage.success('新增成功')
      } else {
        const { password, ...data } = form
        await updateStaff(form.id, data)
        ElMessage.success('编辑成功')
      }
      dialogVisible.value = false
      loadData()
    } catch (e) {
      // 错误已由拦截器处理
    } finally {
      submitLoading.value = false
    }
  })
}

async function handleToggleStatus(row) {
  const action = row.status === 'ACTIVE' ? '禁用' : '启用'
  try {
    await ElMessageBox.confirm(`确定要${action}该客服吗？`, '提示', { type: 'warning' })
    await toggleStaffStatus(row.id, row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE')
    ElMessage.success(`${action}成功`)
    loadData()
  } catch (e) {
    // 用户取消
  }
}

function openReset(row) {
  if (!row.userId) {
    ElMessage.warning('该账号未关联客服档案，无法重置密码')
    return
  }
  resetForm.userId = row.userId
  resetForm.username = row.employeeNo || ''
  resetForm.tempPassword = ''
  resetDone.value = false
  resetVisible.value = true
}

async function handleResetPassword() {
  resetLoading.value = true
  try {
    const res = await resetStaffPassword(resetForm.userId)
    resetForm.tempPassword = res.data || ''
    resetDone.value = true
    ElMessage.success('临时密码已生成，请立即告知用户')
  } catch (e) {
    // 错误已由拦截器处理
  } finally {
    resetLoading.value = false
  }
}

function copyTempPassword() {
  if (resetForm.tempPassword) {
    navigator.clipboard?.writeText(resetForm.tempPassword)
    ElMessage.success('已复制到剪贴板')
  }
}

onMounted(() => {
  loadData()
})
</script>

<style scoped>
.search-card {
  margin-bottom: 16px;
}

.search-card :deep(.el-card__body) {
  padding: 16px 20px;
}

.short-id {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
