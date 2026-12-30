<template>
  <div class="page-container">
    <el-card class="tip-card">
      <div class="tip-row">
        <div>
          <div class="tip-title">知识缺口待办</div>
          <div class="tip-desc">
            机器人未能识别的问题按出现次数排序。「已补充」表示知识库中已有同问题的条目（含草稿/待审核），
            补充答案后可保存为草稿或直接提交审核，审核通过后即刻参与 AI 检索。
          </div>
        </div>
        <el-button type="primary" :icon="Refresh" @click="load">刷新</el-button>
      </div>
    </el-card>

    <el-card>
      <el-table :data="rows" v-loading="loading" stripe style="width:100%">
        <el-table-column type="index" label="#" width="60" />
        <el-table-column prop="question" label="机器人答不出的问题" min-width="300" show-overflow-tooltip />
        <el-table-column prop="count" label="出现次数" width="110" sortable>
          <template #default="{ row }">
            <el-tag type="danger" size="small" effect="dark">{{ row.count }} 次</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="last_time" label="最近出现" width="180" />
        <el-table-column label="补充状态" width="110">
          <template #default="{ row }">
            <el-tag :type="row.added ? 'success' : 'warning'" size="small">
              {{ row.added ? '已补充' : '待补充' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openDeposit(row)">
              {{ row.added ? '再次补充' : '补充答案' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!loading && rows.length===0" description="暂无知识缺口，机器人问答覆盖良好" />
      <el-pagination
        v-model:current-page="pagination.page"
        v-model:page-size="pagination.pageSize"
        :page-sizes="[10, 20, 50]"
        :total="pagination.total"
        layout="total, sizes, prev, pager, next"
        style="margin-top:16px"
        @size-change="load"
        @current-change="load"
      />
    </el-card>

    <!-- 补充答案 -->
    <el-dialog v-model="depositVisible" title="补充知识答案" width="620px" destroy-on-close>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="补充后默认存为草稿，需提交审核并通过才会对外生效"
        style="margin-bottom:14px"
      />
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="问题" prop="question">
          <el-input v-model="form.question" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="分类" prop="category">
          <el-select v-model="form.category" placeholder="请选择分类" style="width:100%" allow-create filterable>
            <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="form.keywords" placeholder="逗号分隔，用于提升检索命中率" />
        </el-form-item>
        <el-form-item label="标准答案" prop="answer">
          <el-input v-model="form.answer" type="textarea" :rows="5" maxlength="1000" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="depositVisible=false">取消</el-button>
        <el-button :loading="saving" @click="submit(false)">保存为草稿</el-button>
        <el-button type="primary" :loading="saving" @click="submit(true)">保存并提交审核</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { getUnknownQuestions, getKnowledgeCategories, createKnowledge, submitKnowledgeReview } from '@/api/ai'

const rows = ref([]), loading = ref(false)
const pagination = reactive({ page: 1, pageSize: 10, total: 0 })
const categories = ref([])

const depositVisible = ref(false), saving = ref(false), formRef = ref(null)
const form = reactive({ question: '', category: '', keywords: '', answer: '' })
const rules = {
  question: [{ required: true, message: '问题不能为空', trigger: 'blur' }],
  answer: [{ required: true, message: '请填写标准答案', trigger: 'blur' }]
}

async function load() {
  loading.value = true
  try {
    const res = await getUnknownQuestions({ page: pagination.page, pageSize: pagination.pageSize })
    rows.value = res.data?.records || []
    pagination.total = res.data?.total || 0
  } catch (e) {
    rows.value = []
    pagination.total = 0
  } finally {
    loading.value = false
  }
}

async function loadCategories() {
  try {
    const res = await getKnowledgeCategories()
    categories.value = res.data || []
  } catch (e) {
    categories.value = []
  }
}

function openDeposit(row) {
  form.question = row.question || ''
  form.category = ''
  form.keywords = ''
  form.answer = ''
  depositVisible.value = true
}

/** submitAfter=true 时，保存后立即提交审核（走 #4 审核流） */
async function submit(submitAfter) {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const res = await createKnowledge({ ...form })
    const newId = res.data?.id
    if (submitAfter && newId) {
      await submitKnowledgeReview(newId)
      ElMessage.success('已保存并提交审核，待管理员审核通过后生效')
    } else {
      ElMessage.success('已保存为草稿，可在知识库页提交审核')
    }
    depositVisible.value = false
    load()
  } catch (e) {
    // 错误已由拦截器提示
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  load()
  loadCategories()
})
</script>

<style scoped>
.tip-card { margin-bottom: 16px; }
.tip-row { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.tip-title { font-size: 16px; font-weight: 600; margin-bottom: 6px; }
.tip-desc { font-size: 12px; color: #909399; line-height: 1.6; }
</style>
