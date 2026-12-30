<template>
  <el-autocomplete
    :model-value="modelValue"
    :fetch-suggestions="fetchSuggestions"
    :placeholder="placeholder"
    :disabled="disabled"
    :clearable="clearable"
    :autocomplete="autocomplete"
    :trigger-on-focus="triggerOnFocus"
    value-key="value"
    style="width: 100%"
    @update:model-value="onInput"
    @blur="onBlur"
    @focus="onFocus"
  >
    <template #default="{ item }">
      <span class="email-suggestion">
        <span class="email-suggestion__prefix">{{ item.prefix }}</span>
        <span class="email-suggestion__suffix">{{ item.suffix }}</span>
      </span>
    </template>
  </el-autocomplete>
</template>

<script setup>
/**
 * 邮箱输入框（带常用邮箱后缀自动补全）
 * 用法：<EmailInput v-model="form.email" />，可直接放在 el-form-item 内，blur 会正常触发校验。
 */
import { useFormItem } from 'element-plus'

defineOptions({ name: 'EmailInput' })

const props = defineProps({
  modelValue: { type: String, default: '' },
  placeholder: { type: String, default: '请输入邮箱' },
  disabled: { type: Boolean, default: false },
  clearable: { type: Boolean, default: true },
  autocomplete: { type: String, default: 'email' },
  triggerOnFocus: { type: Boolean, default: true }
})

const emit = defineEmits(['update:modelValue', 'blur', 'focus', 'change'])

// 让父级 el-form-item 的 blur 校验规则依然生效
const { formItem } = useFormItem()

const EMAIL_SUFFIXES = [
  '@qq.com', '@163.com', '@126.com', '@gmail.com', '@outlook.com',
  '@sina.com', '@sohu.com', '@foxmail.com', '@aliyun.com'
]

function fetchSuggestions(queryString, cb) {
  const q = (queryString || '').trim()
  // 未输入：直接列出常用后缀
  if (!q) {
    cb(EMAIL_SUFFIXES.map(s => ({ value: s, prefix: '', suffix: s })))
    return
  }
  const at = q.indexOf('@')
  // 未输入 @：补全为 前缀 + 后缀
  if (at === -1) {
    cb(EMAIL_SUFFIXES.map(s => ({ value: q + s, prefix: q, suffix: s })))
    return
  }
  const prefix = q.slice(0, at + 1)
  const part = q.slice(at + 1).toLowerCase()
  cb(
    EMAIL_SUFFIXES
      .filter(s => s.slice(1).toLowerCase().startsWith(part))
      .map(s => ({ value: prefix + s.slice(1), prefix, suffix: s.slice(1) }))
  )
}

function onInput(value) {
  emit('update:modelValue', value ?? '')
  emit('change', value ?? '')
}

function onBlur(event) {
  formItem?.validate?.('blur').catch(() => {})
  emit('blur', event)
}

function onFocus(event) {
  emit('focus', event)
}
</script>

<style scoped>
.email-suggestion {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}
.email-suggestion__prefix {
  color: var(--app-text, #303133);
}
.email-suggestion__suffix {
  color: var(--app-text-mute, #909399);
}
</style>
