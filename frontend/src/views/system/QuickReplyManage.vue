<template>
  <div class="page-container">
    <el-card class="search-card">
      <div class="search-bar">
        <el-input v-model="keyword" placeholder="搜索话术标题/内容/标签" clearable style="width:260px" @keyup.enter="load" />
        <el-button type="primary" @click="load">搜索</el-button>
        <el-button @click="keyword=''; load()">重置</el-button>
        <div class="flex-spacer" />
        <el-button type="primary" @click="openForm()">新增话术</el-button>
      </div>
    </el-card>

    <el-card>
      <el-table :data="rows" v-loading="loading" stripe style="width:100%">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="title" label="标题" width="160" show-overflow-tooltip />
        <el-table-column prop="content" label="话术内容" min-width="320" show-overflow-tooltip />
        <el-table-column prop="tag" label="标签" width="120">
          <template #default="{ row }">
            <el-tag v-if="row.tag" size="small" type="info">{{ row.tag }}</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openForm(row)">编辑</el-button>
            <el-button type="danger" link size="small" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!loading && rows.length===0" description="暂无语术，点击右上角「新增话术」添加" />
      <div class="count-tip">共 {{ rows.length }} 条话术（客服在工作台可输入关键词检索并一键填入）</div>
    </el-card>

    <el-dialog v-model="formVisible" :title="form.id ? '编辑话术' : '新增话术'" width="560px" destroy-on-close>
      <el-form :model="form" label-width="80px">
        <el-form-item label="标题" required>
          <el-input v-model="form.title" maxlength="32" show-word-limit placeholder="如：退款流程" />
        </el-form-item>
        <el-form-item label="话术内容" required>
          <el-input v-model="form.content" type="textarea" :rows="5" maxlength="1000" show-word-limit
            placeholder="客服点击后填入输入框的完整回复内容" />
        </el-form-item>
        <el-form-item label="标签">
          <el-input v-model="form.tag" maxlength="20" placeholder="选填，用于关键词检索，如：退款/物流" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible=false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getQuickReplies, saveQuickReply, deleteQuickReply } from '@/api/chat'

const rows = ref([]), loading = ref(false), keyword = ref('')
const formVisible = ref(false), saving = ref(false)
const form = ref({ id: null, title: '', content: '', tag: '' })

async function load() {
  loading.value = true
  try {
    const res = await getQuickReplies(keyword.value || undefined)
    rows.value = res.data || []
  } catch (e) {
    rows.value = []
    ElMessage.error('获取话术失败')
  } finally { loading.value = false }
}

function openForm(row) {
  form.value = row
    ? { id: row.id, title: row.title || '', content: row.content || '', tag: row.tag || '' }
    : { id: null, title: '', content: '', tag: '' }
  formVisible.value = true
}

async function save() {
  if (!form.value.title || !form.value.content) {
    ElMessage.warning('请填写标题与话术内容')
    return
  }
  saving.value = true
  try {
    await saveQuickReply({ ...form.value })
    ElMessage.success(form.value.id ? '话术已更新' : '话术已新增')
    formVisible.value = false
    await load()
  } catch (e) {
    // 错误已由拦截器提示
  } finally { saving.value = false }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确认删除话术「${row.title}」？`, '删除确认', { type: 'warning' })
  } catch { return }
  try {
    await deleteQuickReply(row.id)
    ElMessage.success('话术已删除')
    await load()
  } catch (e) {
    // 错误已由拦截器提示
  }
}

onMounted(load)
</script>

<style scoped>
.search-card { margin-bottom: 16px; }
.search-bar { display: flex; gap: 8px; align-items: center; }
.flex-spacer { flex: 1; }
.count-tip { margin-top: 12px; font-size: 12px; color: #909399; }
</style>
