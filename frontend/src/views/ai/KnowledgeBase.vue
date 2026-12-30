<template>
  <div class="page-container">
    <!-- 搜索栏 -->
    <el-card class="search-card">
      <div class="search-bar">
        <el-input
          v-model="searchForm.keyword"
          placeholder="搜索标题/关键词"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
          @input="onKeywordInput"
        />
        <el-select v-model="searchForm.category" placeholder="分类" clearable style="width: 140px">
          <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <div class="action-bar">
        <el-button type="primary" :icon="Plus" @click="openDialog('add')">新增条目</el-button>
        <el-button v-if="isAdmin" :icon="Upload" @click="handleImport">批量导入</el-button>
        <el-button v-if="isAdmin" :icon="Download" @click="handleExport">导出</el-button>
      </div>
    </el-card>

    <!-- 表格 -->
    <el-card>
      <el-table
        :data="tableData"
        stripe
        v-loading="loading"
        style="width: 100%"
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" width="50" />
        <el-table-column label="ID" width="100">
          <template #default="{ row }">
            <el-tooltip :content="String(row.id ?? '')" placement="top">
              <span class="short-id">{{ shortId(row.id) }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="title" label="问题标题" min-width="250" show-overflow-tooltip />
        <el-table-column prop="category" label="分类" width="120">
          <template #default="{ row }">
            <el-tag size="small">{{ row.category }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="keywords" label="关键词" width="180">
          <template #default="{ row }">
            <el-tag v-for="kw in row.keywords?.slice(0, 3)" :key="kw" size="small" type="info" style="margin: 2px">
              {{ kw }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="answer" label="标准答案" min-width="300" show-overflow-tooltip />
        <el-table-column prop="hitCount" label="命中次数" width="100" />
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-switch
              v-model="row.status"
              active-value="ENABLED"
              inactive-value="DISABLED"
              @change="handleToggleStatus(row)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="180" />
        <el-table-column label="审核状态" width="130">
          <template #default="{ row }">
            <el-tag :type="reviewTagType(row.reviewStatus)" size="small">
              {{ reviewLabel(row.reviewStatus) }}
            </el-tag>
            <div class="version-tip">v{{ row.version || 1 }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button v-if="isAdmin || row.reviewStatus === 'draft'" type="primary" link size="small" @click="openDialog('edit', row)">编辑</el-button>
            <el-button type="primary" link size="small" @click="handleTest(row)">测试</el-button>
            <el-button
              v-if="row.reviewStatus === 'draft'"
              type="warning"
              link
              size="small"
              @click="handleSubmitReview(row)"
            >提交审核</el-button>
            <template v-if="row.reviewStatus === 'pending' && isAdmin">
              <el-button type="success" link size="small" @click="handleApprove(row)">通过</el-button>
              <el-button type="danger" link size="small" @click="handleReject(row)">驳回</el-button>
            </template>
            <el-button v-if="isAdmin" type="danger" link size="small" @click="handleDelete(row)">删除</el-button>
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
    <el-dialog v-model="dialogVisible" :title="dialogType === 'add' ? '新增知识库条目' : '编辑知识库条目'" width="650px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="100px">
        <el-form-item label="问题标题" prop="title">
          <el-input v-model="form.title" placeholder="请输入问题标题" />
        </el-form-item>
        <el-form-item label="分类" prop="category">
          <el-select v-model="form.category" placeholder="请选择分类" style="width: 100%" allow-create filterable>
            <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词" prop="keywords">
          <el-select v-model="form.keywords" multiple placeholder="输入关键词后按回车" filterable allow-create style="width: 100%">
          </el-select>
        </el-form-item>
        <el-form-item label="标准答案" prop="answer">
          <el-input v-model="form.answer" type="textarea" :rows="5" placeholder="请输入标准答案" />
        </el-form-item>
        <el-form-item label="相似问题">
          <el-select v-model="form.similarQuestions" multiple placeholder="输入相似问题后按回车" filterable allow-create style="width: 100%">
          </el-select>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- AI测试对话框 -->
    <el-dialog v-model="testVisible" title="AI回答测试" width="500px" destroy-on-close>
      <div class="test-input">
        <el-input v-model="testQuestion" placeholder="输入测试问题" />
        <el-button type="primary" :loading="testLoading" @click="runTest" style="margin-top: 12px">
          发送测试
        </el-button>
      </div>
      <div v-if="testResult" class="test-result">
        <div class="test-label">AI 回答：</div>
        <div class="test-answer">{{ testResult }}</div>
      </div>
    </el-dialog>

    <!-- 导入对话框 -->
    <el-dialog v-model="importVisible" title="批量导入" width="450px" destroy-on-close>
      <el-upload
        ref="uploadRef"
        :auto-upload="false"
        :limit="1"
        accept=".csv"
        drag
        action=""
      >
        <el-icon :size="48" class="upload-icon"><Upload /></el-icon>
        <div style="margin-top: 12px">拖拽文件到此处，或 <el-link type="primary">点击上传</el-link></div>
        <template #tip>
          <div class="upload-tip">
            支持 UTF-8 编码的 CSV 格式，首行为：问题,分类,关键词,答案
          </div>
        </template>
      </el-upload>

      <template #footer>
        <el-button @click="importVisible = false">取消</el-button>
        <el-button type="primary" :loading="importLoading" @click="submitImport">开始导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { Search, Refresh, Plus, Upload, Download } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useDebounceFn } from '@vueuse/core'
import { useUserStore } from '@/stores/user'
import {
  getKnowledgeList, getKnowledgeCategories,
  createKnowledge, updateKnowledge, deleteKnowledge,
  importKnowledge, exportKnowledge, testAiChat,
  submitKnowledgeReview, approveKnowledge, rejectKnowledge
} from '@/api/ai'

const userStore = useUserStore()
const isAdmin = userStore.isAdmin

const loading = ref(false)
const submitLoading = ref(false)
const testLoading = ref(false)
const importLoading = ref(false)
const dialogVisible = ref(false)
const dialogType = ref('add')
const testVisible = ref(false)
const importVisible = ref(false)
const formRef = ref(null)
const uploadRef = ref(null)
const selectedRows = ref([])

/* ===== 审核流 ===== */
const REVIEW_LABEL = { draft: '草稿', pending: '待审核', published: '已发布' }
const REVIEW_TAG = { draft: 'info', pending: 'warning', published: 'success' }
const reviewLabel = (s) => REVIEW_LABEL[s] || '已发布'
const reviewTagType = (s) => REVIEW_TAG[s] || 'success'

const searchForm = reactive({ keyword: '', category: '' })
// P2·前端防抖：关键字输入停止 400ms 后才触发查询，避免连续输入频繁打后端
const onKeywordInput = useDebounceFn(() => loadData(), 400)
const pagination = reactive({ page: 1, pageSize: 10, total: 0 })
const tableData = ref([])

const categories = ref(['账户问题', '订单咨询', '技术支持', '投诉建议', '支付问题', '物流配送'])

const form = reactive({
  title: '',
  category: '',
  keywords: [],
  answer: '',
  similarQuestions: []
})

const formRules = {
  title: [{ required: true, message: '请输入问题标题', trigger: 'blur' }],
  category: [{ required: true, message: '请选择分类', trigger: 'change' }],
  answer: [{ required: true, message: '请输入标准答案', trigger: 'blur' }]
}

const testQuestion = ref('')
const testResult = ref('')

function shortId(value) {
  const text = String(value ?? '')
  return text.length > 12 ? `...${text.slice(-8)}` : text
}

async function loadData() {
  loading.value = true
  try {
    const res = await getKnowledgeList({
      page: pagination.page,
      pageSize: pagination.pageSize,
      keyword: searchForm.keyword,
      category: searchForm.category || undefined
    })
    tableData.value = res.data?.records || res.data || []
    pagination.total = res.data?.total || 0
  } catch (e) {
    tableData.value = []
    pagination.total = 0
    ElMessage.error('知识库服务暂不可用')
  } finally {
    loading.value = false
  }
}

async function loadCategories() {
  try {
    const res = await getKnowledgeCategories()
    if (res.data) {
      categories.value = res.data
    }
  } catch (e) {
    // 使用默认分类
  }
}

function handleSearch() {
  pagination.page = 1
  loadData()
}

function handleReset() {
  searchForm.keyword = ''
  searchForm.category = ''
  handleSearch()
}

function handleSelectionChange(rows) {
  selectedRows.value = rows
}

function openDialog(type, row = null) {
  dialogType.value = type
  if (type === 'edit' && row) {
    Object.assign(form, { ...row })
  } else {
    Object.assign(form, { title: '', category: '', keywords: [], answer: '', similarQuestions: [] })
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
        await createKnowledge(form)
        ElMessage.success('新增成功')
      } else {
        await updateKnowledge(form.id, form)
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
  try {
    const newStatus = row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED'
    await updateKnowledge(row.id, { status: newStatus })
    ElMessage.success(newStatus === 'ENABLED' ? '已启用' : '已禁用')
  } catch (e) {
    row.status = row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED'
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定要删除 "${row.title}" 吗？`, '提示', { type: 'warning' })
    await deleteKnowledge(row.id)
    ElMessage.success('删除成功')
    loadData()
  } catch (e) {
    // 用户取消
  }
}

/* ===== 审核流操作 ===== */
async function handleSubmitReview(row) {
  try {
    await submitKnowledgeReview(row.id)
    ElMessage.success('已提交审核，等待管理员审核通过后才会对外生效')
    loadData()
  } catch (e) {
    // 错误已由拦截器提示
  }
}

async function handleApprove(row) {
  try {
    await approveKnowledge(row.id)
    ElMessage.success(`审核通过，「${row.title}」已发布并参与 AI 检索`)
    loadData()
  } catch (e) {
    // 错误已由拦截器提示
  }
}

async function handleReject(row) {
  let remark = ''
  try {
    const res = await ElMessageBox.prompt('请输入驳回原因（将反馈给提交人）', '驳回知识条目', {
      inputPlaceholder: '如：答案与最新政策不符',
      inputValidator: (v) => (v && v.trim() ? true : '请填写驳回原因')
    })
    remark = res.value
  } catch { return }
  try {
    await rejectKnowledge(row.id, remark)
    ElMessage.success('已驳回并退回草稿')
    loadData()
  } catch (e) {
    // 错误已由拦截器提示
  }
}

function handleTest(row) {
  testQuestion.value = row.title
  testResult.value = ''
  testVisible.value = true
}

async function runTest() {
  if (!testQuestion.value.trim()) {
    ElMessage.warning('请输入测试问题')
    return
  }
  testLoading.value = true
  try {
    const res = await testAiChat({ question: testQuestion.value })
    testResult.value = res.data?.answer || 'AI 无法回答该问题'
  } catch (e) {
    testResult.value = '测试失败，请检查AI服务是否正常运行'
  } finally {
    testLoading.value = false
  }
}

function handleImport() {
  importVisible.value = true
}

async function submitImport() {
  const files = uploadRef.value?.uploadFiles
  if (!files || files.length === 0) {
    ElMessage.warning('请选择文件')
    return
  }
  importLoading.value = true
  try {
    const csvText = await files[0].raw.text()
    const rows = csvText.replace(/^\uFEFF/, '').split(/\r?\n/).filter(Boolean)
    const records = rows.slice(1).map((line) => {
      const values = line.split(',').map(value => value.trim().replace(/^"|"$/g, ''))
      return { question: values[0], category: values[1], keywords: values[2], answer: values[3], status: 1 }
    }).filter(item => item.question && item.answer)
    if (records.length === 0) {
      ElMessage.warning('未读取到有效数据，请检查 CSV 表头和内容')
      return
    }
    await importKnowledge(records)
    ElMessage.success('导入成功')
    importVisible.value = false
    loadData()
  } catch (e) {
    // 错误已由拦截器处理
  } finally {
    importLoading.value = false
  }
}

async function handleExport() {
  try {
    const res = await exportKnowledge({
      keyword: searchForm.keyword,
      category: searchForm.category
    })
    const rows = Array.isArray(res.data) ? res.data : []
    const cell = value => `"${String(value == null ? '' : value).replace(/"/g, '""')}"`
    const csv = [
      ['问题', '分类', '关键词', '答案', '状态'].map(cell).join(','),
      ...rows.map(row => [row.question, row.category, row.keywords, row.answer, row.status === 1 ? '启用' : '停用'].map(cell).join(','))
    ].join('\n')
    const blob = new Blob([`\uFEFF${csv}`], { type: 'text/csv;charset=utf-8' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = `知识库导出_${new Date().getTime()}.csv`
    link.click()
    URL.revokeObjectURL(link.href)
    ElMessage.success(`导出成功，共 ${rows.length} 条`)
  } catch (e) {
    ElMessage.error('知识库导出失败')
  }
}

onMounted(() => {
  loadCategories()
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

.test-input {
  margin-bottom: 16px;
}

.test-label {
  font-size: var(--app-fs-body);
  font-weight: 600;
  color: var(--app-text);
  margin-bottom: 8px;
}

/* 测试结果区：卡片内嵌块，用次级底色 + 描边与卡片白底区分 */
.test-answer {
  padding: 16px;
  background: var(--app-surface-2);
  border: 1px solid var(--app-border);
  border-radius: 8px;
  color: var(--app-text-sub);
  line-height: 1.6;
  font-size: var(--app-fs-body);
}

/* 导入弹窗的上传区提示 */
.upload-icon {
  color: var(--app-text-mute);
}

.upload-tip {
  color: var(--app-text-mute);
  font-size: var(--app-fs-xs);
  margin-top: 8px;
}

/* 审核状态 */
.version-tip {
  font-size: var(--app-fs-xs);
  color: var(--app-text-mute);
  margin-top: 2px;
}

</style>
