<template>
  <div class="system-config">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>系统配置</span>
          <el-button type="primary" size="small" @click="showAddDialog">新增配置</el-button>
        </div>
      </template>

      <!-- 常用配置快捷区：布尔型渲染开关，复杂型给维护入口 -->
      <el-card
        v-for="item in featuredConfigs"
        :key="item.key"
        shadow="never"
        class="switch-card"
      >
        <div class="switch-row">
          <div class="switch-info">
            <div class="switch-title">{{ item.title }}</div>
            <div class="switch-desc">{{ item.desc }}</div>
          </div>

          <!-- 布尔型配置：开关 -->
          <el-switch
            v-if="item.type === 'boolean'"
            v-model="featuredState[item.key]"
            :loading="featuredLoading[item.key]"
            active-text="开启"
            inactive-text="关闭"
            @change="(val) => toggleFeatured(item, val)"
          />

          <!-- 复杂型配置（JSON 等）：摘要 + 跳转维护，不做开关 -->
          <div v-else class="switch-action">
            <span class="value-summary">{{ summaryOf(item) }}</span>
            <el-button type="primary" plain size="small" @click="goMaintain(item)">
              {{ item.actionText }}
            </el-button>
          </div>
        </div>
      </el-card>

      <el-form :inline="true" :model="filterForm" class="filter-form">
        <el-form-item label="关键词">
          <el-input v-model="filterForm.keyword" placeholder="搜索配置键/说明" clearable style="width: 240px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadData">查询</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column prop="configKey" label="配置键" width="220" />
        <el-table-column prop="configValue" label="配置值" show-overflow-tooltip />
        <el-table-column prop="description" label="说明" width="200" show-overflow-tooltip />
        <el-table-column prop="updateTime" label="更新时间" width="170" />
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" link @click="showEditDialog(row)">编辑</el-button>
            <el-popconfirm title="确认删除？" @confirm="handleDelete(row.id)">
              <template #reference>
                <el-button size="small" type="danger" link>删除</el-button>
              </template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pagination"
        v-model:current-page="filterForm.current"
        v-model:page-size="filterForm.size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        @change="loadData"
      />
    </el-card>

    <!-- 新增/编辑对话框 -->
    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑配置' : '新增配置'" width="500px">
      <el-form :model="configForm" label-width="80px" ref="formRef" :rules="rules">
        <el-form-item label="配置键" prop="configKey">
          <el-input v-model="configForm.configKey" placeholder="请输入配置键" :disabled="isEdit" />
        </el-form-item>
        <el-form-item label="配置值" prop="configValue">
          <el-input v-model="configForm.configValue" type="textarea" :rows="3" placeholder="请输入配置值" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="configForm.description" placeholder="请输入配置说明" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleSave" :loading="saving">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import systemApi from '@/api/system'

const router = useRouter()

const loading = ref(false)
const saving = ref(false)
const tableData = ref([])
const total = ref(0)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref(null)

// ============ 顶部快捷区配置 ============
// 说明：布尔型（true/false）配置自动渲染为开关；
//       JSON / 长文本等复杂配置不做开关（开关表达不了），改为“摘要 + 跳转维护入口”。
const featuredConfigs = [
  {
    key: 'auth.login.lock.enabled',
    type: 'boolean',
    title: '登录失败锁定',
    desc: '开启后，同一账号连续输错密码 5 次将被锁定 30 分钟；关闭后不再锁定（演示/调试时可临时关闭）。',
    fallback: true,
    enabledMsg: '已开启登录失败锁定',
    disabledMsg: '已关闭登录失败锁定'
  },
  {
    key: 'chat.ai_transfer_need_confirm',
    type: 'boolean',
    title: 'AI 转人工需客服确认',
    desc: '开启后，AI 判定需转人工时会先通知目标客服确认再接单；关闭后直接分配给空闲客服。',
    fallback: false,
    enabledMsg: '已开启：AI 转人工需客服确认',
    disabledMsg: '已关闭：AI 转人工将直接分配'
  },
  {
    key: 'chat.reception_mode',
    type: 'boolean',
    title: '客服自动接入',
    desc: '总开关，覆盖所有「转人工」来源（访客手动 + AI 自动）。开启后系统自动把排队会话分配给空闲客服；关闭后由客服在工作台手动点击「接待新客户」。',
    fallback: true,
    enabledMsg: '已开启：转人工会话自动分配客服',
    disabledMsg: '已关闭：转人工需客服手动接待'
  },
  {
    key: 'chat.quick_replies',
    type: 'action',
    title: '客服快捷回复模板',
    desc: '客服工作台「快捷回复」使用的话术模板（JSON 数组）。内容较长，建议到专页维护。',
    actionText: '去话术库维护',
    route: '/system/quick-replies'
  }
]

const featuredState = reactive({})    // key -> boolean（开关状态）
const featuredLoading = reactive({})  // key -> boolean（开关 loading）
const featuredRaw = reactive({})      // key -> 原始字符串
const featuredDesc = reactive({})     // key -> 原 description（保存时沿用，避免覆盖）

// 布尔值容错解析：兼容 true / "true" / 1 / yes / auto 等写法
const parseBoolean = (val, dft) => {
  if (val === null || val === undefined || val === '') return dft
  if (typeof val === 'boolean') return val
  const s = String(val).trim().replace(/^["']|["']$/g, '').toLowerCase()
  if (s === 'true' || s === '1' || s === 'yes' || s === 'on' || s === 'auto') return true
  if (s === 'false' || s === '0' || s === 'no' || s === 'off' || s === 'manual') return false
  return dft
}

const loadFeatured = async () => {
  try {
    const res = await systemApi.listConfigs({ current: 1, size: 200 })
    const records = res.data.records || []
    const map = {}
    records.forEach((r) => { map[r.configKey] = r })

    featuredConfigs.forEach((item) => {
      const row = map[item.key]
      featuredRaw[item.key] = row ? row.configValue : ''
      featuredDesc[item.key] = row ? row.description : ''
      if (item.type === 'boolean') {
        featuredState[item.key] = row
          ? parseBoolean(row.configValue, item.fallback)
          : item.fallback
      }
    })
  } catch (e) {
    // 拉取失败时回落到各自的默认值，保证开关可用
    featuredConfigs.forEach((item) => {
      if (item.type === 'boolean') featuredState[item.key] = item.fallback
    })
  }
}

const toggleFeatured = async (item, val) => {
  featuredLoading[item.key] = true
  try {
    await systemApi.saveConfig({
      configKey: item.key,
      configValue: val ? 'true' : 'false',
      // 沿用原说明；历史上为空才补一个默认说明
      description: featuredDesc[item.key] || `${item.title} true-开启 false-关闭`
    })
    featuredDesc[item.key] = featuredDesc[item.key] || `${item.title} true-开启 false-关闭`
    ElMessage.success(val ? item.enabledMsg : item.disabledMsg)
    loadData()
  } catch (e) {
    featuredState[item.key] = !val // 失败回滚
    ElMessage.error('保存失败')
  } finally {
    featuredLoading[item.key] = false
  }
}

const summaryOf = (item) => {
  const raw = featuredRaw[item.key]
  if (!raw) return '未配置'
  try {
    const arr = JSON.parse(raw)
    if (Array.isArray(arr)) return `已配置 ${arr.length} 条模板`
  } catch (e) {
    // 非 JSON，退化为文本摘要
  }
  return raw.length > 40 ? `${raw.slice(0, 40)}…` : raw
}

const goMaintain = (item) => {
  if (item.route) router.push(item.route)
}

// ============ 表格 ============
const filterForm = reactive({
  current: 1,
  size: 10,
  keyword: ''
})

const configForm = reactive({
  id: null,
  configKey: '',
  configValue: '',
  description: ''
})

const rules = {
  configKey: [{ required: true, message: '请输入配置键', trigger: 'blur' }],
  configValue: [{ required: true, message: '请输入配置值', trigger: 'blur' }]
}

const loadData = async () => {
  loading.value = true
  try {
    const res = await systemApi.listConfigs({
      current: filterForm.current,
      size: filterForm.size,
      keyword: filterForm.keyword || undefined
    })
    tableData.value = res.data.records || []
    total.value = res.data.total || 0
  } catch (e) {
    ElMessage.error('加载配置失败')
  } finally {
    loading.value = false
  }
}

const showAddDialog = () => {
  isEdit.value = false
  configForm.id = null
  configForm.configKey = ''
  configForm.configValue = ''
  configForm.description = ''
  dialogVisible.value = true
}

const showEditDialog = (row) => {
  isEdit.value = true
  configForm.id = row.id
  configForm.configKey = row.configKey
  configForm.configValue = row.configValue
  configForm.description = row.description || ''
  dialogVisible.value = true
}

const handleSave = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    await systemApi.saveConfig({
      id: configForm.id,
      configKey: configForm.configKey,
      configValue: configForm.configValue,
      description: configForm.description
    })
    ElMessage.success(isEdit.value ? '配置已更新' : '配置已添加')
    dialogVisible.value = false
    loadData()
    loadFeatured()
  } catch (e) {
    ElMessage.error('保存失败')
  } finally {
    saving.value = false
  }
}

const handleDelete = async (id) => {
  try {
    await systemApi.deleteConfig(id)
    ElMessage.success('配置已删除')
    loadData()
    loadFeatured()
  } catch (e) {
    ElMessage.error('删除失败')
  }
}

onMounted(() => {
  loadData()
  loadFeatured()
})
</script>

<style scoped>
.system-config {
  min-height: 100%;
  padding: 24px;
  background:
    radial-gradient(720px 380px at 0% 0%, rgba(63, 133, 255, .13), transparent 68%),
    radial-gradient(620px 360px at 100% 8%, rgba(16, 175, 184, .10), transparent 68%),
    var(--app-bg);
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.filter-form {
  margin-bottom: 16px;
}
.switch-card {
  margin-bottom: 12px;
  background: rgba(244, 249, 255, .78) !important;
  border-color: rgba(173, 204, 239, .62);
  box-shadow: 0 6px 16px rgba(32, 71, 118, .06) !important;
}
.switch-card:last-of-type {
  margin-bottom: 16px;
}
.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.switch-info {
  min-width: 0;
}
.switch-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.switch-desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
.switch-action {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}
.value-summary {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
