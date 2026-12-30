<template>
  <div class="page-container ai-settings">
    <!-- ===== 运行模式 ===== -->
    <el-card class="settings-card">
      <template #header>
        <div class="card-header">
          <span>运行模式</span>
          <el-tag :type="config.enabled ? 'success' : 'info'">
            {{ config.enabled ? 'AI 优先（大模型）' : '知识库（TF-IDF）' }}
          </el-tag>
        </div>
      </template>
      <div class="mode-row">
        <div class="mode-desc">
          <div class="mode-title">启用大模型主通道</div>
          <div class="mode-sub">关闭后直接走 TF-IDF 知识库检索，不发任何外部请求。回答来源可通过下方降级明细核对。</div>
        </div>
        <el-switch v-model="config.enabled" @change="handleToggleEnabled" />
      </div>
    </el-card>

    <!-- ===== 运行统计 ===== -->
    <el-card class="settings-card">
      <template #header>
        <div class="card-header"><span>运行统计</span></div>
      </template>
      <el-row :gutter="16">
        <el-col v-for="card in statCards" :key="card.label" :xs="12" :sm="6">
          <div class="stat-card">
            <div class="stat-head">
              <span class="stat-label">{{ card.label }}</span>
              <span class="stat-icon" :class="card.iconClass">
                <el-icon :size="15"><component :is="card.icon" /></el-icon>
              </span>
            </div>
            <div class="stat-value">{{ card.value }}</div>
          </div>
        </el-col>
      </el-row>
    </el-card>

    <!-- ===== API 配置 ===== -->
    <el-card class="settings-card">
      <template #header>
        <div class="card-header">
          <span>API 配置</span>
          <el-button size="small" :loading="testLoading" @click="handleTest">连通性测试</el-button>
        </div>
      </template>

      <el-form :model="configForm" label-width="140px" class="config-form">
        <el-form-item v-for="field in formFields" :key="field.key" :label="field.label">
          <el-select
            v-if="field.isSelect"
            v-model="configForm[field.key]"
            :placeholder="field.placeholder"
            filterable
            allow-create
            style="max-width: 520px; width: 100%"
          >
            <el-option
              v-for="opt in field.options"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>

          <!-- API 密钥：默认只展示掩码状态，避免浏览器把登录密码自动填进空输入框后误提交 -->
          <div v-else-if="field.type === 'apikey'" class="apikey-field">
            <div v-if="!keyState.editing" class="apikey-view">
              <el-tag :type="keyState.hasKey ? 'success' : 'info'" size="small" disable-transitions>
                {{ keyState.hasKey ? '已配置' : '未配置' }}
              </el-tag>
              <span v-if="keyState.masked" class="apikey-mask">{{ keyState.masked }}</span>
              <span v-else class="apikey-mask apikey-mask--empty">尚未配置密钥，调用大模型会直接降级到知识库</span>
              <span v-if="keyState.hasKey" class="apikey-source">
                {{ keyState.source === 'db' ? '保存于数据库' : '来自环境变量 .env' }}
              </span>
              <div class="apikey-ops">
                <el-button size="small" @click="startEditKey">{{ keyState.hasKey ? '更换密钥' : '配置密钥' }}</el-button>
                <el-button v-if="keyState.hasKey" size="small" type="danger" plain @click="handleClearKey">清除</el-button>
              </div>
            </div>
            <div v-else class="apikey-edit">
              <el-input
                v-model="configForm['llm.api-key']"
                type="password"
                show-password
                autocomplete="new-password"
                name="scs-llm-api-key"
                :id="keyInputId"
                :placeholder="keyState.hasKey ? '粘贴新密钥；留空或取消表示不修改' : '粘贴 API Key'"
                style="max-width: 520px"
                @focus="keyState.focused = true"
                @input="onKeyInput"
              />
              <el-button size="small" @click="cancelEditKey">取消</el-button>
            </div>
          </div>

          <el-input
            v-else-if="!field.isNumber"
            v-model="configForm[field.key]"
            :type="field.isSecret ? 'password' : 'text'"
            :placeholder="field.placeholder"
            :show-password="field.isSecret"
            style="max-width: 520px"
          />
          <el-input-number
            v-else
            v-model="configForm[field.key]"
            :min="field.min"
            :max="field.max"
            style="max-width: 260px"
          />
          <div class="field-desc">{{ field.desc }}</div>
        </el-form-item>

        <!-- 模型管理：添加模型 + 获取模型 + 单选当前模型 -->
        <el-form-item label="模型">
          <div class="model-manager">
            <div v-if="modelList.length === 0" class="field-desc">暂无模型，点击下方「添加模型」或「获取模型」</div>
            <div v-for="(m, idx) in modelList" :key="m" class="model-row">
              <el-radio v-model="selectedModel" :label="m" size="small">{{ m }}</el-radio>
              <el-button link type="danger" size="small" @click="removeModel(idx)">删除</el-button>
            </div>
            <div class="model-actions">
              <template v-if="addingModel">
                <el-input
                  v-model="newModelName"
                  size="small"
                  placeholder="如 deepseek-chat"
                  style="width: 220px"
                  @keyup.enter="confirmAddModel"
                />
                <el-button size="small" type="primary" @click="confirmAddModel">确认</el-button>
                <el-button size="small" @click="cancelAddModel">取消</el-button>
              </template>
              <template v-else>
                <el-button size="small" @click="startAddModel">+ 添加模型</el-button>
              </template>
              <el-button size="small" :loading="fetchingModels" @click="handleFetchModels">获取模型</el-button>
            </div>
            <div class="field-desc">选中即当前使用模型；保存配置后生效。</div>
          </div>
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :loading="saving" @click="handleSaveConfig">保存配置</el-button>
        </el-form-item>
      </el-form>

      <div v-if="testResult" class="test-result" :class="testResult.ok ? 'is-ok' : 'is-fail'">
        <div class="test-line">
          <el-tag :type="testResult.ok ? 'success' : 'danger'" size="small">
            {{ testResult.ok ? '连接成功' : '连接失败' }}
          </el-tag>
          <span v-if="testResult.status" class="test-status">{{ testResult.status }}</span>
          <span v-if="testResult.elapsedMs != null" class="test-elapsed">耗时 {{ testResult.elapsedMs }}ms</span>
        </div>
        <div v-if="testResult.detail" class="test-detail">{{ testResult.detail }}</div>
      </div>
    </el-card>

    <!-- ===== AI 回答记录 / 降级明细 ===== -->
    <el-card class="settings-card">
      <template #header>
        <div class="card-header">
          <span>AI 回答记录 / 降级明细</span>
        </div>
      </template>

      <div class="search-bar">
        <el-select v-model="recordFilter.source" placeholder="回答通道" clearable style="width: 180px" @change="reloadRecords">
          <el-option label="大模型回答" value="LLM" />
          <el-option label="知识库降级回答" value="TFIDF" />
          <el-option label="元问题直答" value="META" />
          <el-option label="兜底回答" value="NONE" />
        </el-select>
        <el-button :icon="Refresh" @click="reloadRecords">刷新</el-button>
      </div>

      <el-table :data="records" v-loading="recordsLoading" stripe style="width: 100%">
        <el-table-column prop="customerMessage" label="客户消息" min-width="200" show-overflow-tooltip />
        <el-table-column label="回答通道" width="130">
          <template #default="{ row }">
            <el-tag size="small" :type="sourceTagType(row.source)">{{ sourceLabel(row.source) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="降级原因" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.reason">{{ row.reason }}</span>
            <span v-else class="text-mute">—</span>
          </template>
        </el-table-column>
        <el-table-column label="置信度" width="90">
          <template #default="{ row }">{{ row.confidence ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="转人工" width="80">
          <template #default="{ row }">
            <el-tag v-if="row.isTransferredToHuman === 1" size="small" type="warning">是</el-tag>
            <span v-else class="text-mute">否</span>
          </template>
        </el-table-column>
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper">
        <el-pagination
          v-model:current-page="recordPagination.page"
          v-model:page-size="recordPagination.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="recordPagination.total"
          layout="total, sizes, prev, pager, next"
          @size-change="loadRecords"
          @current-change="loadRecords"
        />
      </div>
    </el-card>

    <!-- ===== 未命中问题沉淀 ===== -->
    <el-card class="settings-card">
      <template #header>
        <div class="card-header">
          <span>未命中问题沉淀</span>
          <span class="header-hint">系统无法回答的问题，可一键转为知识库条目</span>
        </div>
      </template>

      <el-table :data="unknownList" v-loading="unknownLoading" stripe style="width: 100%">
        <el-table-column prop="question" label="客户问题" min-width="260" show-overflow-tooltip />
        <el-table-column prop="count" label="出现次数" width="100" />
        <el-table-column label="最后出现" width="180">
          <template #default="{ row }">{{ formatTime(row.lastTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openDeposit(row)">转知识条目</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper">
        <el-pagination
          v-model:current-page="unknownPagination.page"
          v-model:page-size="unknownPagination.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="unknownPagination.total"
          layout="total, sizes, prev, pager, next"
          @size-change="loadUnknown"
          @current-change="loadUnknown"
        />
      </div>
    </el-card>

    <!-- 转知识条目对话框 -->
    <el-dialog v-model="depositVisible" title="转为知识库条目" width="560px" destroy-on-close>
      <el-form :model="depositForm" :rules="depositRules" ref="depositFormRef" label-width="100px">
        <el-form-item label="问题标题" prop="question">
          <el-input v-model="depositForm.question" placeholder="请输入问题标题" />
        </el-form-item>
        <el-form-item label="分类" prop="category">
          <el-input v-model="depositForm.category" placeholder="如：账号问题、产品咨询" />
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="depositForm.keywords" placeholder="用逗号分隔，如：退货,退款,运费" />
        </el-form-item>
        <el-form-item label="标准答案" prop="answer">
          <el-input v-model="depositForm.answer" type="textarea" :rows="5" placeholder="请输入标准答案" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="depositVisible = false">取消</el-button>
        <el-button type="primary" :loading="depositLoading" @click="handleDeposit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { Refresh, Cpu, CircleCheck, Warning, ChatDotRound } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getAiConfig, updateAiConfig, testAiConfig, fetchAiModels,
  getSourceStats, getIntentRecords, getUnknownQuestions,
  createKnowledge, AI_CONFIG_CLEAR
} from '@/api/ai'

/** 数字字段的默认值，输入框被清空时用它兜底，避免把 "null"/"NaN" 写进配置 */
const NUMBER_FIELDS = [
  { key: 'llm.timeout-ms', fallback: 8000 },
  { key: 'llm.max-tokens', fallback: 512 },
  { key: 'llm.context-limit', fallback: 20 }
]

const config = reactive({ enabled: true })
const configForm = reactive({
  'llm.base-url': '',
  'llm.model': '',
  'llm.models': '[]',
  'llm.api-key': '',
  'llm.timeout-ms': 8000,
  'llm.max-tokens': 512,
  'llm.context-limit': 20
})
/**
 * 密钥编辑态。
 *
 * 关键点：editing=false 时页面上根本不存在密钥输入框，浏览器密码管理器无从下手；
 * 只有管理员点了「更换密钥」才渲染输入框，且必须 focus 过 + 有内容才认为是有效输入
 * （keyState.dirty）。这样即使浏览器自动填充，也不会被当成"要改密钥"提交上去。
 */
const keyState = reactive({
  editing: false,
  focused: false,
  dirty: false,
  hasKey: false,
  masked: '',
  source: 'env'
})
// 随机 id/name 降低被密码管理器当成"登录表单密码框"的概率（与模板里的 name 一致）
const keyInputId = `llm-api-key-${Math.random().toString(36).slice(2, 9)}`

// 模型管理：可增删的列表 + 当前选中模型
const modelList = ref([])
const selectedModel = ref('')
const addingModel = ref(false)
const newModelName = ref('')
const fetchingModels = ref(false)
const DEFAULT_MODELS = ['deepseek-chat', 'deepseek-reasoner']

const saving = ref(false)
const testLoading = ref(false)
const testResult = ref(null)

const stats = ref({ total: 0, llmCount: 0, tfidfCount: 0, noneCount: 0, transferredCount: 0, llmRate: 0, tfidfRate: 0, transferRate: 0 })

const statCards = computed(() => [
  { label: '处理量', value: stats.value.total, icon: ChatDotRound, iconClass: 'stat-icon--primary' },
  { label: 'LLM 命中率', value: `${stats.value.llmRate}%`, icon: CircleCheck, iconClass: 'stat-icon--success' },
  { label: '知识库降级率', value: `${stats.value.tfidfRate}%`, icon: Warning, iconClass: 'stat-icon--warning' },
  { label: '转人工率', value: `${stats.value.transferRate}%`, icon: Cpu, iconClass: 'stat-icon--primary' }
])

const formFields = computed(() => [
  { key: 'llm.base-url', label: 'Base URL', desc: '服务商基址，如 https://api.deepseek.com（可带 /v1）。', placeholder: 'https://api.deepseek.com' },
  { key: 'llm.api-key', label: 'API 密钥', type: 'apikey', desc: '默认只显示掩码状态；点「更换密钥」才输入，留空不修改。' },
  { key: 'llm.timeout-ms', label: '超时 (ms)', isNumber: true, min: 1000, max: 60000, desc: '单次请求超时，超时即降级到知识库' },
  { key: 'llm.max-tokens', label: '最大生成', isNumber: true, min: 16, max: 4096, desc: '生成上限' },
  { key: 'llm.context-limit', label: '上下文条数', isNumber: true, min: 1, max: 100, desc: '拼进提示词的知识条目上限' }
])

const records = ref([])
const recordsLoading = ref(false)
const recordFilter = reactive({ source: '' })
const recordPagination = reactive({ page: 1, pageSize: 10, total: 0 })

const unknownList = ref([])
const unknownLoading = ref(false)
const unknownPagination = reactive({ page: 1, pageSize: 10, total: 0 })

const depositVisible = ref(false)
const depositLoading = ref(false)
const depositFormRef = ref(null)
const depositForm = reactive({ question: '', category: '', keywords: '', answer: '' })
const depositRules = {
  question: [{ required: true, message: '请输入问题标题', trigger: 'blur' }],
  answer: [{ required: true, message: '请输入标准答案', trigger: 'blur' }]
}

function sourceLabel(source) {
  if (source === 'LLM') return '大模型回答'
  if (source === 'TFIDF') return '知识库降级'
  if (source === 'META') return '元问题直答'
  return '兜底'
}
function sourceTagType(source) {
  if (source === 'LLM') return 'success'
  if (source === 'TFIDF') return 'warning'
  if (source === 'META') return 'primary'
  return 'info'
}
function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 19)
}

async function loadConfig() {
  try {
    const res = await getAiConfig()
    const data = res.data || {}
    config.enabled = !!data.enabled
    const items = data.items || []

    // 先解析模型清单，给默认值兜底
    const modelItem = items.find(item => item.key === 'llm.models')
    let models = []
    try {
      const raw = modelItem?.value || modelItem?.dbValue
      models = raw ? JSON.parse(raw) : []
    } catch {
      models = []
    }
    if (!Array.isArray(models) || models.length === 0) {
      models = [...DEFAULT_MODELS]
    }
    modelList.value = models.filter(m => typeof m === 'string' && m.trim() !== '')

    for (const item of items) {
      if (item.key in configForm) {
        if (item.key === 'llm.api-key') {
          // 掩码值不回填输入框，只更新"已配置"状态展示
          configForm['llm.api-key'] = ''
          keyState.hasKey = item.hasKey === true
          keyState.masked = item.hasKey ? (item.value || '') : ''
          keyState.source = item.source === 'db' ? 'db' : 'env'
        } else if (item.key === 'llm.enabled') {
          config.enabled = item.value === 'true'
        } else if (item.key === 'llm.timeout-ms' || item.key === 'llm.max-tokens' || item.key === 'llm.context-limit') {
          configForm[item.key] = Number(item.value) || 0
        } else if (item.key === 'llm.model') {
          configForm['llm.model'] = item.value || ''
          selectedModel.value = configForm['llm.model'] || modelList.value[0] || ''
        } else {
          configForm[item.key] = item.value || ''
        }
      }
    }
    // 如果后端没有 llm.model，默认选中第一个
    if (!selectedModel.value && modelList.value.length > 0) {
      selectedModel.value = modelList.value[0]
    }
    configForm['llm.models'] = JSON.stringify(modelList.value)
  } catch (e) {
    ElMessage.error('加载 AI 配置失败')
  }
}

async function handleToggleEnabled() {
  try {
    await updateAiConfig({ 'llm.enabled': String(config.enabled) })
    ElMessage.success(config.enabled ? '已启用大模型主通道' : '已切换为知识库模式')
  } catch (e) {
    config.enabled = !config.enabled
  }
}

/**
 * 保存配置。
 *
 * 只提交有值的字段：数字框被清空时不提交（否则会把 "null"/"undefined" 写进配置），
 * 密钥只在管理员真的输入过（dirty）时才提交，其余情况一律不动已有密钥。
 */
async function handleSaveConfig() {
  const payload = {}
  const putIfPresent = (key, raw) => {
    const value = raw === null || raw === undefined ? '' : String(raw).trim()
    if (value !== '') payload[key] = value
  }

  // 模型：当前选中 + 清单 JSON
  const models = [...modelList.value]
  const currentModel = selectedModel.value || models[0] || ''
  if (currentModel) {
    payload['llm.model'] = currentModel
  }
  payload['llm.models'] = JSON.stringify(models)

  putIfPresent('llm.base-url', configForm['llm.base-url'])
  for (const field of NUMBER_FIELDS) {
    const parsed = Number(configForm[field.key])
    payload[field.key] = String(Number.isFinite(parsed) ? parsed : field.fallback)
  }

  if (keyState.dirty) {
    const key = String(configForm['llm.api-key'] || '').trim()
    // 主流服务商的 Key 都远长于 16 位；短值基本是浏览器把登录密码自动填进来了
    if (key.length < 16) {
      try {
        await ElMessageBox.confirm(
          `你输入的密钥只有 ${key.length} 位，看起来不像 API Key（可能是浏览器自动填充的登录密码）。仍要保存吗？`,
          '密钥长度异常',
          { type: 'warning', confirmButtonText: '仍要保存', cancelButtonText: '重新输入' }
        )
      } catch {
        return
      }
    }
    payload['llm.api-key'] = key
  }

  saving.value = true
  try {
    await updateAiConfig(payload)
    ElMessage.success('配置已保存，立即生效')
    resetKeyEditing()
    loadConfig()
  } catch (e) {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

function resetKeyEditing() {
  configForm['llm.api-key'] = ''
  keyState.editing = false
  keyState.focused = false
  keyState.dirty = false
}

function startEditKey() {
  configForm['llm.api-key'] = ''
  keyState.focused = false
  keyState.dirty = false
  keyState.editing = true
}

function cancelEditKey() {
  resetKeyEditing()
}

/** 只有管理员 focus 过输入框、且里面确实有内容，才认为是"要改密钥" */
function onKeyInput(value) {
  keyState.dirty = keyState.focused && String(value || '').trim() !== ''
}

/* ================= 模型管理 ================= */

function startAddModel() {
  addingModel.value = true
  newModelName.value = ''
}

function cancelAddModel() {
  addingModel.value = false
  newModelName.value = ''
}

function confirmAddModel() {
  const name = newModelName.value.trim()
  if (!name) {
    ElMessage.warning('请输入模型名')
    return
  }
  if (modelList.value.includes(name)) {
    ElMessage.warning('该模型已在列表中')
    return
  }
  modelList.value.push(name)
  if (!selectedModel.value) {
    selectedModel.value = name
  }
  addingModel.value = false
  newModelName.value = ''
  ElMessage.success('已添加模型，记得点「保存配置」生效')
}

function removeModel(idx) {
  const removed = modelList.value.splice(idx, 1)[0]
  if (selectedModel.value === removed) {
    selectedModel.value = modelList.value[0] || ''
  }
}

async function handleFetchModels() {
  fetchingModels.value = true
  try {
    const list = await fetchAiModels()
    if (!list || list.length === 0) {
      ElMessage.warning('未拉取到模型，请检查 Base URL 和 API Key 是否配置正确')
      return
    }
    // 合并到现有列表，不删除用户手动添加的
    for (const name of list) {
      if (!modelList.value.includes(name)) {
        modelList.value.push(name)
      }
    }
    if (!selectedModel.value || !modelList.value.includes(selectedModel.value)) {
      selectedModel.value = modelList.value[0]
    }
    ElMessage.success(`已拉取 ${list.length} 个模型`)
  } catch (e) {
    ElMessage.error('获取模型失败')
  } finally {
    fetchingModels.value = false
  }
}

async function handleClearKey() {
  try {
    await ElMessageBox.confirm(
      keyState.source === 'db'
        ? '将删除数据库中保存的密钥。若 .env 里也配置了密钥，清除后会自动回退到 .env 的值。'
        : '当前密钥来自 .env，清除数据库记录后仍然生效。确定清除吗？',
      '清除 API 密钥',
      { type: 'warning', confirmButtonText: '清除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await updateAiConfig({ 'llm.api-key': AI_CONFIG_CLEAR })
    ElMessage.success('已清除保存的密钥')
    resetKeyEditing()
    loadConfig()
  } catch (e) {
    // 拦截器已提示
  }
}

async function handleTest() {
  testLoading.value = true
  testResult.value = null
  try {
    const res = await testAiConfig()
    testResult.value = res.data
  } catch (e) {
    testResult.value = { ok: false, status: 'ERROR', detail: '调用失败，请检查后端服务' }
  } finally {
    testLoading.value = false
  }
}

async function loadStats() {
  try {
    const res = await getSourceStats()
    stats.value = res.data || stats.value
  } catch (e) {
    // 忽略统计加载失败
  }
}

async function loadRecords() {
  recordsLoading.value = true
  try {
    const res = await getIntentRecords({
      page: recordPagination.page,
      pageSize: recordPagination.pageSize,
      source: recordFilter.source || undefined
    })
    records.value = res.data?.records || []
    recordPagination.total = res.data?.total || 0
  } catch (e) {
    records.value = []
  } finally {
    recordsLoading.value = false
  }
}
function reloadRecords() {
  recordPagination.page = 1
  loadRecords()
}

async function loadUnknown() {
  unknownLoading.value = true
  try {
    const res = await getUnknownQuestions({
      page: unknownPagination.page,
      pageSize: unknownPagination.pageSize
    })
    unknownList.value = res.data?.records || []
    unknownPagination.total = res.data?.total || 0
  } catch (e) {
    unknownList.value = []
  } finally {
    unknownLoading.value = false
  }
}

function openDeposit(row) {
  depositForm.question = row.question || ''
  depositForm.category = ''
  depositForm.keywords = ''
  depositForm.answer = ''
  depositVisible.value = true
}

async function handleDeposit() {
  const valid = await depositFormRef.value?.validate().catch(() => false)
  if (!valid) return
  depositLoading.value = true
  try {
    await createKnowledge({
      question: depositForm.question,
      category: depositForm.category || '未分类',
      keywords: depositForm.keywords,
      answer: depositForm.answer,
      status: 1
    })
    ElMessage.success('已加入知识库')
    depositVisible.value = false
    loadUnknown()
  } catch (e) {
    // 拦截器已提示
  } finally {
    depositLoading.value = false
  }
}

onMounted(() => {
  loadConfig()
  loadStats()
  loadRecords()
  loadUnknown()
})
</script>

<style scoped>
.settings-card {
  margin-bottom: 20px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.header-hint {
  font-size: var(--app-fs-xs);
  color: var(--app-text-mute);
}

/* 运行模式 */
.mode-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
}
.mode-title {
  font-size: var(--app-fs-body);
  font-weight: 600;
  color: var(--app-text);
}
.mode-sub {
  font-size: var(--app-fs-xs);
  color: var(--app-text-mute);
  margin-top: 4px;
}

/* 表单 */
.config-form :deep(.el-form-item__label) {
  font-weight: 500;
}
.field-desc {
  font-size: var(--app-fs-xs);
  color: var(--app-text-mute);
  line-height: 1.5;
  margin-top: 4px;
}

/* 密钥字段：默认状态行 + 操作按钮 */
.apikey-field { width: 100%; max-width: 640px; }
.apikey-view {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
}
.apikey-mask {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: var(--app-fs-sm);
  color: var(--app-text);
}
.apikey-mask--empty { font-family: inherit; color: var(--app-text-mute); }
.apikey-source {
  font-size: var(--app-fs-xs);
  color: var(--app-text-mute);
}
.apikey-ops { display: flex; gap: 8px; }
.apikey-edit { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

/* 连通性测试结果 */
.test-result {
  margin-top: 12px;
  padding: 12px 16px;
  border-radius: 8px;
  border: 1px solid var(--app-border);
  background: var(--app-surface-2);
}
.test-result.is-ok { border-color: var(--app-success, #10b981); }
.test-result.is-fail { border-color: var(--app-danger, #ef4444); }
.test-line {
  display: flex;
  align-items: center;
  gap: 8px;
}
.test-status {
  font-weight: 600;
  color: var(--app-text);
  font-size: var(--app-fs-sm);
}
.test-elapsed {
  color: var(--app-text-mute);
  font-size: var(--app-fs-xs);
}
.test-detail {
  margin-top: 6px;
  font-size: var(--app-fs-xs);
  color: var(--app-text-sub);
  word-break: break-all;
  line-height: 1.5;
}

/* 统计卡片 */
.stat-card {
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  padding: 16px 18px;
  box-shadow: var(--app-shadow-sm);
  margin-bottom: 8px;
}
.stat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.stat-label {
  font-size: var(--app-fs-sm);
  color: var(--app-text-mute);
  font-weight: 500;
}
.stat-icon {
  width: 26px;
  height: 26px;
  border-radius: var(--app-radius-sm);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.stat-icon--primary { background: var(--app-primary-soft); color: var(--app-primary); }
.stat-icon--success { background: var(--app-success-soft); color: var(--app-success); }
.stat-icon--warning { background: var(--app-warning-soft); color: var(--app-warning); }
.stat-value {
  font-size: 24px;
  font-weight: 700;
  color: var(--app-text);
  margin-top: 8px;
}

.text-mute { color: var(--app-text-mute); }
</style>
