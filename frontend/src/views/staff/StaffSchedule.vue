<template>
  <div class="page-container">
    <el-card class="status-card">
      <div class="status-row">
        <div>
          <span class="status-label">当前服务状态：</span>
          <el-tag :type="serviceTime.inService ? 'success' : 'info'" effect="dark" size="small">
            {{ serviceTime.inService ? '服务中' : '非服务时间' }}
          </el-tag>
          <span class="status-hours">营业时间：{{ serviceTime.workHoursText || '-' }}</span>
          <span class="status-hours">今日班次 {{ serviceTime.shiftCount ?? 0 }} 个 / {{ serviceTime.staffCount ?? 0 }} 人</span>
        </div>
        <el-button size="small" @click="loadServiceTime">刷新</el-button>
      </div>
    </el-card>

    <el-card>
      <template #header>
        <span>排班管理</span>
      </template>
      <div class="tab-toolbar">
        <el-date-picker
          v-model="scheduleRange"
          type="daterange"
          unlink-panels
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width:260px"
        />
        <el-button type="primary" @click="loadSchedules">查询</el-button>
        <el-button @click="quickToday">今天</el-button>
        <div class="flex-spacer" />
        <el-button type="primary" @click="openScheduleForm">新增班次</el-button>
      </div>

      <el-table :data="schedules" v-loading="scheduleLoading" stripe style="width:100%">
        <el-table-column prop="workDate" label="日期" width="130" />
        <el-table-column prop="staffName" label="客服" width="130">
          <template #default="{ row }">{{ row.staffName || row.staffId }}</template>
        </el-table-column>
        <el-table-column label="班次" width="120">
          <template #default="{ row }">
            <el-tag size="small">{{ shiftLabel(row.shiftType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="时间段" width="160">
          <template #default="{ row }">{{ row.startTime }} - {{ row.endTime }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button type="danger" link size="small" @click="removeSchedule(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!scheduleLoading && schedules.length===0" description="所选范围暂无排班" />
    </el-card>

    <!-- 新增班次 -->
    <el-dialog v-model="scheduleFormVisible" title="新增班次" width="520px" destroy-on-close>
      <el-form :model="scheduleForm" label-width="90px">
        <el-form-item label="客服" required>
          <el-select v-model="scheduleForm.staffId" placeholder="请选择客服" style="width:100%" filterable>
            <el-option v-for="s in staffOptions" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="日期" required>
          <el-date-picker v-model="scheduleForm.workDate" type="date" value-format="YYYY-MM-DD" style="width:100%" />
        </el-form-item>
        <el-form-item label="班次">
          <el-select v-model="scheduleForm.shiftType" style="width:100%" @change="onShiftChange">
            <el-option value="morning" label="早班 09:00-13:00" />
            <el-option value="afternoon" label="中班 13:00-18:00" />
            <el-option value="night" label="晚班 18:00-22:00" />
            <el-option value="day" label="全天 09:00-18:00" />
          </el-select>
        </el-form-item>
        <el-form-item label="开始时间" required>
          <el-input v-model="scheduleForm.startTime" placeholder="HH:mm" style="width:140px" />
        </el-form-item>
        <el-form-item label="结束时间" required>
          <el-input v-model="scheduleForm.endTime" placeholder="HH:mm" style="width:140px" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="scheduleForm.remark" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="scheduleFormVisible=false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitSchedule">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getStaffList } from '@/api/staff'
import { getSchedules, createSchedule, deleteSchedule, getServiceTime } from '@/api/schedule'

const serviceTime = reactive({ inService: true, workHoursText: '-', shiftCount: 0, staffCount: 0 })

const scheduleRange = ref([])
const schedules = ref([]), scheduleLoading = ref(false)
const staffOptions = ref([])
const scheduleFormVisible = ref(false), saving = ref(false)
const scheduleForm = reactive({ staffId: null, staffName: '', workDate: '', shiftType: 'day', startTime: '09:00', endTime: '18:00', remark: '' })

const SHIFT_LABEL = { morning: '早班', afternoon: '中班', night: '晚班', day: '全天' }
const shiftLabel = (t) => SHIFT_LABEL[t] || t

async function loadServiceTime() {
  try {
    const res = await getServiceTime()
    Object.assign(serviceTime, res.data || {})
  } catch (e) {
    // 静默失败
  }
}

async function loadStaffOptions() {
  try {
    const res = await getStaffList({ page: 1, pageSize: 100 })
    staffOptions.value = (res.data?.records || []).map(s => ({ id: s.id, name: s.name || s.realName || s.username }))
  } catch (e) {
    staffOptions.value = []
  }
}

function defaultRange() {
  const today = new Date()
  const end = new Date(today.getTime() + 6 * 86400000)
  const fmt = (d) => d.toISOString().slice(0, 10)
  return [fmt(today), fmt(end)]
}

async function loadSchedules() {
  scheduleLoading.value = true
  try {
    const params = {}
    if (scheduleRange.value?.length === 2) {
      params.startDate = scheduleRange.value[0]
      params.endDate = scheduleRange.value[1]
    }
    const res = await getSchedules(params)
    schedules.value = res.data || []
  } catch (e) {
    schedules.value = []
  } finally {
    scheduleLoading.value = false
  }
}

function quickToday() {
  const today = new Date().toISOString().slice(0, 10)
  scheduleRange.value = [today, today]
  loadSchedules()
}

function onShiftChange(type) {
  const preset = {
    morning: ['09:00', '13:00'],
    afternoon: ['13:00', '18:00'],
    night: ['18:00', '22:00'],
    day: ['09:00', '18:00']
  }[type]
  if (preset) {
    scheduleForm.startTime = preset[0]
    scheduleForm.endTime = preset[1]
  }
}

function openScheduleForm() {
  scheduleForm.staffId = null
  scheduleForm.staffName = ''
  scheduleForm.workDate = new Date().toISOString().slice(0, 10)
  scheduleForm.shiftType = 'day'
  scheduleForm.startTime = '09:00'
  scheduleForm.endTime = '18:00'
  scheduleForm.remark = ''
  scheduleFormVisible.value = true
}

async function submitSchedule() {
  if (!scheduleForm.staffId) {
    ElMessage.warning('请选择客服')
    return
  }
  if (!scheduleForm.workDate) {
    ElMessage.warning('请选择排班日期')
    return
  }
  saving.value = true
  try {
    const staff = staffOptions.value.find(s => s.id === scheduleForm.staffId)
    await createSchedule({ ...scheduleForm, staffName: staff?.name || '' })
    ElMessage.success('排班已保存')
    scheduleFormVisible.value = false
    loadSchedules()
    loadServiceTime()
  } catch (e) {
    // 错误已由拦截器提示
  } finally {
    saving.value = false
  }
}

async function removeSchedule(row) {
  try {
    await ElMessageBox.confirm(`确认删除 ${row.workDate} ${row.startTime}-${row.endTime} 的排班？`, '删除确认', { type: 'warning' })
  } catch { return }
  try {
    await deleteSchedule(row.id)
    ElMessage.success('排班已删除')
    loadSchedules()
    loadServiceTime()
  } catch (e) {
    // 错误已由拦截器提示
  }
}

onMounted(() => {
  scheduleRange.value = defaultRange()
  loadServiceTime()
  loadStaffOptions()
  loadSchedules()
})
</script>

<style scoped>
.status-card { margin-bottom: 16px; }
.status-row { display: flex; align-items: center; justify-content: space-between; }
.status-label { font-size: 13px; color: #909399; }
.status-hours { font-size: 13px; color: #606266; margin-left: 14px; }
.tab-toolbar { display: flex; gap: 8px; align-items: center; margin-bottom: 12px; }
.flex-spacer { flex: 1; }
</style>
