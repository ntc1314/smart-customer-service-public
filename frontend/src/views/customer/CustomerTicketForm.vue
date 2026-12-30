<template>
  <div class="ticket-form">
    <el-card>
      <template #header>创建工单</template>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" placeholder="请简要描述您的问题（限100字）" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="优先级" prop="priority">
          <el-select v-model="form.priority">
            <el-option label="低" value="low"/>
            <el-option label="普通" value="medium"/>
            <el-option label="高" value="high"/>
            <el-option label="紧急" value="urgent"/>
          </el-select>
        </el-form-item>
        <el-form-item label="问题描述" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="7" maxlength="2000" show-word-limit/>
        </el-form-item>
        <!-- 图片附件：客户创建工单时附上截图/照片，方便客服快速定位问题 -->
        <el-form-item label="图片附件">
          <div class="image-attach-area">
            <div class="image-preview-list" v-if="attachments.length > 0">
              <div class="image-preview-item" v-for="(img, idx) in attachments" :key="idx">
                <el-image :src="img" fit="cover" class="preview-thumb" preview-teleported :preview-src-list="attachments" :initial-index="idx" />
                <span class="preview-remove" @click="removeAttachment(idx)" title="移除">&times;</span>
              </div>
            </div>
            <el-button :icon="Picture" size="small" :loading="uploading" @click="triggerImagePicker" :disabled="attachments.length >= 5">
              {{ attachments.length > 0 ? '继续添加' : '添加图片' }}
            </el-button>
            <span class="attach-hint">最多 5 张，每张不超过 5MB</span>
            <input ref="imageInput" type="file" accept="image/*" multiple style="display:none" @change="onImagesSelected" />
          </div>
        </el-form-item>
        <el-form-item>
          <el-button @click="$router.back()">取消</el-button>
          <el-button type="primary" :loading="loading" @click="submit">提交</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Picture } from '@element-plus/icons-vue'
import { createWorkOrder } from '@/api/workorder'
import { uploadChatImage } from '@/api/chat'
import { postWorkOrderMessage } from '@/api/workorder'
import { useRoute } from 'vue-router'

const route = useRoute()
const formRef = ref(null)
const loading = ref(false)
const uploading = ref(false)
const imageInput = ref(null)
const attachments = ref([])

const form = reactive({ title: '', priority: 'medium', description: '' })
const rules = {
  title: [{ required: true, message: '请输入工单标题', trigger: 'blur' }],
  description: [{ required: true, message: '请输入问题描述', trigger: 'blur' }]
}

function triggerImagePicker() {
  imageInput.value?.click()
}

async function onImagesSelected(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  if (!files.length) return
  // 限制总数不超过 5 张
  const slots = 5 - attachments.value.length
  if (slots <= 0) { ElMessage.warning('最多添加 5 张图片'); return }
  const toUpload = files.slice(0, slots)
  uploading.value = true
  try {
    for (const file of toUpload) {
      if (file.size > 5 * 1024 * 1024) { ElMessage.warning(`文件 ${file.name} 超过 5MB 限制`); continue }
      const res = await uploadChatImage(file)
      const url = res.data?.url || res.data
      if (url) attachments.value.push(url)
    }
    if (toUpload.some(f => f.size <= 5 * 1024 * 1024)) ElMessage.success('图片已添加')
  } catch (err) {
    ElMessage.error(err?.message || '图片上传失败')
  } finally {
    uploading.value = false
  }
}

function removeAttachment(idx) {
  attachments.value.splice(idx, 1)
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    // 先创建工单拿到 orderId
    const res = await createWorkOrder(form)
    const orderId = res.data?.id || res.data
    if (!orderId) throw new Error('创建工单成功但未返回 ID')
    // 如果有附件图片，作为 IMAGE 消息追加到工单对话中（复用工单消息的图片通道）
    if (attachments.value.length > 0 && orderId) {
      for (const url of attachments.value) {
        await postWorkOrderMessage(orderId, {
          content: url,
          contentType: 'IMAGE',
          mediaUrl: url,
          senderName: '客户'
        }).catch(() => {})
      }
    }
    ElMessage.success('工单已提交')
    window.history.back()
  } catch (e) {
    ElMessage.error(e.message || '提交失败，请重试')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.ticket-form { max-width: 760px; margin: auto }
.el-select { width: 180px }

.image-attach-area {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.image-preview-list {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.image-preview-item {
  position: relative;
  width: 96px;
  height: 96px;
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid var(--el-border-color-light);
}

.preview-thumb {
  width: 96px;
  height: 96px;
}

.preview-remove {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 20px;
  height: 20px;
  line-height: 18px;
  text-align: center;
  background: rgba(0,0,0,0.55);
  color: #fff;
  border-radius: 50%;
  font-size: 14px;
  cursor: pointer;
  transition: background 0.15s;
}
.preview-remove:hover { background: rgba(220,38,38,0.85); }

.attach-hint {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
</style>
