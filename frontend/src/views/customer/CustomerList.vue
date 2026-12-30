<template>
  <div class="page-container">
    <el-card class="search-card">
      <div class="search-bar">
        <el-input v-model="keyword" placeholder="搜索姓名/手机号" clearable style="width:220px" @keyup.enter="load" />
        <el-button type="primary" @click="load">搜索</el-button>
        <el-button @click="keyword=''; load()">重置</el-button>
      </div>
    </el-card>

    <el-card>
      <el-table :data="rows" v-loading="loading" stripe style="width:100%">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="name" label="姓名" width="120" />
        <el-table-column prop="phone" label="手机号" width="140" />
        <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip />
        <el-table-column prop="source" label="来源" width="100" />
        <el-table-column label="VIP等级" width="100">
          <template #default="{ row }">
            <el-tag :type="vipTagType(row.vipLevel)" size="small">{{ vipLabel(row.vipLevel) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="openDetail(row)">查看详情</el-button>
            <el-button type="primary" link size="small" @click="openEdit(row)">编辑</el-button>
            <el-button type="warning" link size="small" @click="openReset(row)">重置密码</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!loading && rows.length===0" description="暂无客户数据" />
      <el-pagination v-model:current-page="page" v-model:page-size="size"
        :page-sizes="[10,20,50]" :total="total"
        layout="total, sizes, prev, pager, next"
        @size-change="load" @current-change="load"
        style="margin-top:16px" />
    </el-card>

    <!-- 客户详情 -->
    <el-dialog v-model="detailVisible" title="客户详情 · 服务全记录" width="960px" destroy-on-close>
      <el-descriptions :column="2" border size="small" style="margin-bottom:20px">
        <el-descriptions-item label="姓名">{{ current.name }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ current.phone }}</el-descriptions-item>
        <el-descriptions-item label="邮箱">{{ current.email }}</el-descriptions-item>
        <el-descriptions-item label="来源">{{ current.source }}</el-descriptions-item>
        <el-descriptions-item label="VIP等级">
          <el-tag :type="vipTagType(current.vipLevel)" size="small">{{ vipLabel(current.vipLevel) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="备注" :span="2">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-tabs v-model="activeTab">
        <el-tab-pane :label="`历史咨询(${sessions.length})`" name="sessions">
          <el-table :data="sessions" v-loading="sessionsLoading" stripe size="small" style="width:100%">
            <el-table-column prop="sessionId" label="会话ID" width="150" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status==='closed'?'info':row.status==='active'?'success':'warning'" size="small">
                  {{ row.status === 'closed' ? '已结束' : row.status === 'active' ? '进行中' : '等待中' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="开始时间" width="160" />
            <el-table-column prop="staffName" label="客服" width="90" />
            <el-table-column prop="type" label="类型" width="95">
              <template #default="{ row }">
                <el-tag :type="row.type==='ai'?'warning':''" size="small">
                  {{ row.type === 'ai' ? 'AI会话' : '人工客服' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="70" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link size="small" @click="openSession(row)">查看</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!sessionsLoading && sessions.length===0" description="暂无咨询记录" />
        </el-tab-pane>

        <el-tab-pane :label="`历史工单(${workOrders.length})`" name="workorders">
          <el-table :data="workOrders" v-loading="ordersLoading" stripe size="small" style="width:100%">
            <el-table-column prop="orderNo" label="工单号" width="150" show-overflow-tooltip />
            <el-table-column prop="title" label="标题" min-width="150" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="statusType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="创建时间" width="160" />
            <el-table-column label="操作" width="70" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link size="small" @click="openWorkOrder(row)">查看</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!ordersLoading && workOrders.length===0" description="暂无工单记录" />
        </el-tab-pane>

        <el-tab-pane :label="`投诉记录(${complaints.length})`" name="complaints">
          <div class="tab-toolbar">
            <el-button type="primary" plain size="small" @click="openComplaintForm">代录投诉</el-button>
          </div>
          <el-table :data="complaints" v-loading="complaintsLoading" stripe size="small" style="width:100%">
            <el-table-column prop="title" label="投诉标题" min-width="150" show-overflow-tooltip />
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="complaintStatusType(row.status)" size="small">{{ complaintStatusLabel(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="handlerName" label="处理人" width="90" />
            <el-table-column prop="createTime" label="投诉时间" width="160" />
            <el-table-column label="操作" width="70" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link size="small" @click="openComplaint(row)">查看</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!complaintsLoading && complaints.length===0" description="暂无投诉记录" />
        </el-tab-pane>

        <!-- 「客户回访」暂存中：FEATURE_FOLLOW_UP=false 时不渲染；标签页与全部脚本逻辑均保留，改 true 即恢复 -->
        <el-tab-pane v-if="FEATURE_FOLLOW_UP" :label="`回访记录(${followUps.length})`" name="followUps">
          <div class="tab-toolbar">
            <el-button type="primary" plain size="small" @click="openFollowUpForm">新建回访</el-button>
          </div>
          <el-table :data="followUps" v-loading="followUpsLoading" stripe size="small" style="width:100%">
            <el-table-column prop="content" label="回访内容" min-width="180" show-overflow-tooltip />
            <el-table-column label="来源" width="110">
              <template #default="{ row }">
                <el-tag v-if="row.source === 'bad_review'" type="danger" size="small">差评自动</el-tag>
                <span v-else>-</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status==='done'?'success':'warning'" size="small">
                  {{ row.status === 'done' ? '已完成' : '待回访' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="visitorName" label="回访人" width="90" />
            <el-table-column prop="visitTime" label="回访时间" width="160" />
            <el-table-column label="操作" width="70" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link size="small" @click="openFollowUp(row)">查看</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!followUpsLoading && followUps.length===0" description="暂无回访记录" />
        </el-tab-pane>
      </el-tabs>
    </el-dialog>

    <!-- 历史咨询详情：聊天记录 -->
    <el-dialog v-model="sessionVisible" :title="`咨询详情 · ${sessionForm.sessionId || ''}`" width="640px" destroy-on-close>
      <el-descriptions :column="2" border size="small" style="margin-bottom:12px">
        <el-descriptions-item label="状态">{{ sessionForm.status === 'closed' ? '已结束' : sessionForm.status === 'active' ? '进行中' : '等待中' }}</el-descriptions-item>
        <el-descriptions-item label="类型">{{ sessionForm.type === 'ai' ? 'AI会话' : '人工客服' }}</el-descriptions-item>
        <el-descriptions-item label="客服">{{ sessionForm.staffName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="开始时间">{{ sessionForm.createTime || '-' }}</el-descriptions-item>
      </el-descriptions>
      <div class="msg-list" v-loading="messagesLoading">
        <div v-for="m in messages" :key="m.id" class="msg-item" :class="m.senderType">
          <div class="msg-meta">
            <span class="msg-role">{{ m.senderType === 'customer' ? '客户' : m.senderType === 'staff' ? '客服' : 'AI' }}</span>
            <span class="msg-time">{{ m.createTime }}</span>
          </div>
          <div class="msg-body">
            <span v-if="m.recalled" class="msg-recalled">此消息已撤回</span>
            <span v-else>{{ m.content }}</span>
            <el-image v-if="!m.recalled && m.mediaUrl" :src="m.mediaUrl" fit="cover" class="msg-img"
              :preview-src-list="[m.mediaUrl]" preview-teleported />
          </div>
        </div>
        <el-empty v-if="!messagesLoading && messages.length===0" description="暂无聊天记录" />
      </div>
      <template #footer><el-button @click="sessionVisible=false">关闭</el-button></template>
    </el-dialog>

    <!-- 历史工单详情 -->
    <el-dialog v-model="orderVisible" title="工单详情" width="620px" destroy-on-close>
      <el-descriptions :column="2" border size="small" v-loading="orderDetailLoading">
        <el-descriptions-item label="工单号">{{ orderDetail.orderNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="statusType(orderDetail.status)" size="small">{{ statusLabel(orderDetail.status) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="标题" :span="2">{{ orderDetail.title || '-' }}</el-descriptions-item>
        <el-descriptions-item label="分类">{{ orderDetail.category || '-' }}</el-descriptions-item>
        <el-descriptions-item label="优先级">{{ orderDetail.priority || '-' }}</el-descriptions-item>
        <el-descriptions-item label="处理人">{{ orderDetail.handler || '-' }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ orderDetail.createTime || '-' }}</el-descriptions-item>
        <el-descriptions-item label="问题描述" :span="2">{{ orderDetail.description || '-' }}</el-descriptions-item>
        <el-descriptions-item label="解决时间">{{ orderDetail.resolveTime || '-' }}</el-descriptions-item>
        <el-descriptions-item label="关闭时间">{{ orderDetail.closeTime || '-' }}</el-descriptions-item>
      </el-descriptions>
      <template #footer><el-button @click="orderVisible=false">关闭</el-button></template>
    </el-dialog>

    <!-- 投诉 / 回访 记录详情 -->
    <el-dialog v-model="recordVisible" :title="recordKind === 'complaint' ? '投诉详情' : '回访详情'" width="600px" destroy-on-close>
      <el-descriptions :column="1" border size="small">
        <template v-if="recordKind === 'complaint'">
          <el-descriptions-item label="投诉标题">{{ record.title }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="complaintStatusType(record.status)" size="small">{{ complaintStatusLabel(record.status) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="投诉内容">{{ record.content }}</el-descriptions-item>
          <el-descriptions-item label="处理人">{{ record.handlerName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="处理回复">{{ record.reply || '-' }}</el-descriptions-item>
          <el-descriptions-item label="投诉时间">{{ record.createTime }}</el-descriptions-item>
        </template>
        <template v-else>
          <el-descriptions-item label="关联对象">
            {{ relatedTypeLabel(record.relatedType) }}{{ record.relatedId ? ' · ' + record.relatedId : '' }}
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="record.status==='done'?'success':'warning'" size="small">
              {{ record.status === 'done' ? '已完成' : '待回访' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="回访内容">{{ record.content }}</el-descriptions-item>
          <el-descriptions-item label="差评/问题原因">{{ record.reason || '-' }}</el-descriptions-item>
          <el-descriptions-item label="处理措施">{{ record.measure || '-' }}</el-descriptions-item>
          <el-descriptions-item label="回访结果">{{ record.result || '-' }}</el-descriptions-item>
          <el-descriptions-item label="回访人">{{ record.visitorName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="回访时间">{{ record.visitTime || '-' }}</el-descriptions-item>
        </template>
      </el-descriptions>

      <!-- 处理：投诉可流转状态 / 回访可录结果 -->
      <el-form :model="recordPatch" label-width="80px" style="margin-top:16px">
        <el-form-item v-if="recordKind === 'complaint'" label="状态">
          <el-select v-model="recordPatch.status" style="width:100%">
            <el-option value="pending" label="待处理" />
            <el-option value="processing" label="处理中" />
            <el-option value="resolved" label="已解决" />
            <el-option value="closed" label="已关闭" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="recordKind === 'complaint'" label="处理回复">
          <el-input v-model="recordPatch.reply" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
        <el-form-item v-if="recordKind === 'followUp'" label="状态">
          <el-select v-model="recordPatch.status" style="width:100%">
            <el-option value="planned" label="待回访" />
            <el-option value="done" label="已完成" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="recordKind === 'followUp'" label="原因">
          <el-input v-model="recordPatch.reason" type="textarea" :rows="2" maxlength="500" show-word-limit
            placeholder="与客户沟通后记录的差评/问题原因" />
        </el-form-item>
        <el-form-item v-if="recordKind === 'followUp'" label="处理措施">
          <el-input v-model="recordPatch.measure" type="textarea" :rows="2" maxlength="500" show-word-limit
            placeholder="已采取的补救/改进措施" />
        </el-form-item>
        <el-form-item v-if="recordKind === 'followUp'" label="回访结果">
          <el-input v-model="recordPatch.result" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="recordVisible=false">关闭</el-button>
        <el-button type="primary" :loading="recordSaving" @click="saveRecord">保存</el-button>
      </template>
    </el-dialog>

    <!-- 代录投诉 -->
    <el-dialog v-model="complaintFormVisible" title="代录投诉" width="520px" destroy-on-close>
      <el-form :model="complaintForm" label-width="80px">
        <el-form-item label="投诉标题" required>
          <el-input v-model="complaintForm.title" maxlength="128" placeholder="如：响应太慢" />
        </el-form-item>
        <el-form-item label="投诉内容" required>
          <el-input v-model="complaintForm.content" type="textarea" :rows="4" maxlength="1000" show-word-limit />
        </el-form-item>
        <el-form-item label="处理人">
          <el-input v-model="complaintForm.handlerName" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="complaintFormVisible=false">取消</el-button>
        <el-button type="primary" :loading="recordSaving" @click="submitComplaint">提交</el-button>
      </template>
    </el-dialog>

    <!-- 新建回访（同受 FEATURE_FOLLOW_UP 开关控制，暂存保留） -->
    <el-dialog v-if="FEATURE_FOLLOW_UP" v-model="followUpFormVisible" title="新建回访" width="520px" destroy-on-close>
      <el-form :model="followUpForm" label-width="80px">
        <el-form-item label="关联类型">
          <el-select v-model="followUpForm.relatedType" clearable placeholder="选填" style="width:100%">
            <el-option value="session" label="会话" />
            <el-option value="workorder" label="工单" />
            <el-option value="complaint" label="投诉" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联ID">
          <el-input v-model="followUpForm.relatedId" placeholder="选填，如会话ID / 工单ID" />
        </el-form-item>
        <el-form-item label="回访内容" required>
          <el-input v-model="followUpForm.content" type="textarea" :rows="3" maxlength="1000" show-word-limit />
        </el-form-item>
        <el-form-item label="原因">
          <el-input v-model="followUpForm.reason" type="textarea" :rows="2" maxlength="500" show-word-limit
            placeholder="选填，如客户不满的具体原因" />
        </el-form-item>
        <el-form-item label="处理措施">
          <el-input v-model="followUpForm.measure" type="textarea" :rows="2" maxlength="500" show-word-limit
            placeholder="选填，已采取的补救措施" />
        </el-form-item>
        <el-form-item label="回访人">
          <el-input v-model="followUpForm.visitorName" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="followUpFormVisible=false">取消</el-button>
        <el-button type="primary" :loading="recordSaving" @click="submitFollowUp">提</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" title="编辑客户" width="520px" destroy-on-close>
      <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-width="80px">
        <el-form-item label="姓名" prop="name"><el-input v-model="editForm.name" /></el-form-item>
        <el-form-item label="手机号" prop="phone"><el-input v-model="editForm.phone" /></el-form-item>
        <el-form-item label="邮箱" prop="email"><EmailInput v-model="editForm.email" /></el-form-item>
        <el-form-item label="来源"><el-input v-model="editForm.source" /></el-form-item>
        <el-form-item label="VIP等级">
          <el-select v-model="editForm.vipLevel" style="width:100%">
            <el-option :value="0" label="0 - 普通" />
            <el-option :value="1" label="1 - 银卡" />
            <el-option :value="2" label="2 - 金卡" />
            <el-option :value="3" label="3 - 钻石" />
          </el-select>
          <div class="form-tip">VIP 等级影响智能排队优先级（I1）：每升一级等同多等待 60 秒的权重，钻石客户优先接入。</div>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="editForm.remark" type="textarea" :rows="4" maxlength="500" show-word-limit /></el-form-item>
      </el-form>
      <template #footer><el-button @click="editVisible=false">取消</el-button><el-button type="primary" :loading="editLoading" @click="saveEdit">保存</el-button></template>
    </el-dialog>

    <!-- 重置密码对话框（方案B：系统生成临时密码，客户下次登录强制改密） -->
    <el-dialog v-model="resetVisible" title="重置密码" width="440px" destroy-on-close>
      <el-alert
        v-if="!resetDone"
        type="warning"
        :closable="false"
        show-icon
        title="重置后系统将生成临时密码"
        description="原密码立即失效；客户首次用临时密码登录时，会被要求设置新密码。"
        style="margin-bottom: 16px"
      />
      <template v-else>
        <el-alert
          type="success"
          :closable="false"
          show-icon
          title="临时密码已生成"
          description="请立即通过安全渠道告知客户，该密码仅展示这一次。"
          style="margin-bottom: 16px"
        />
        <el-form label-width="80px">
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
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getCustomerList, getCustomerSessions, getCustomerWorkOrders, updateCustomer, resetCustomerPassword,
  getCustomerComplaints, addCustomerComplaint, updateCustomerComplaint,
  getCustomerFollowUps, addCustomerFollowUp, updateCustomerFollowUp,
  getSessionMessages, getWorkOrderDetail
} from '@/api/customer'
import EmailInput from '@/components/EmailInput.vue'

const rows = ref([]), loading = ref(false), keyword = ref(''), page = ref(1), size = ref(10), total = ref(0)
const detailVisible = ref(false), activeTab = ref('sessions'), current = ref({})
const sessions = ref([]), sessionsLoading = ref(false)
const workOrders = ref([]), ordersLoading = ref(false)
const complaints = ref([]), complaintsLoading = ref(false)
const followUps = ref([]), followUpsLoading = ref(false)

/**
 * 「客户回访」功能开关 —— 2026-09-30 起暂时关闭前端入口（代码暂存，不删）。
 *
 * 背景：回访闭环要连带改动的东西较多（跨服务 ID 口径、状态流转、通知链路），
 * 在录制答辩演示视频阶段先隐藏，避免展示半成品。
 *
 * 影响范围：仅控制模板中的「回访记录」标签页与「新建回访」对话框。
 * 后端接口（`/customer/{id}/follow-ups`、`/customer/internal/follow-ups`）、
 * `customer_follow_up` 表、以及下方全部脚本逻辑
 * （`loadFollowUps` / `openFollowUp` / `openFollowUpForm` / `submitFollowUp` 等）
 * **均原样保留**，未删任何一行。
 *
 * 恢复方式：把此常量改为 `true` 即可，无需其他改动。
 */
const FEATURE_FOLLOW_UP = false
const editVisible = ref(false), editLoading = ref(false), editFormRef = ref(null)

/* ===== 360° 详情弹窗状态 ===== */
const sessionVisible = ref(false), sessionForm = ref({}), messages = ref([]), messagesLoading = ref(false)
const orderVisible = ref(false), orderDetail = ref({}), orderDetailLoading = ref(false)
const recordVisible = ref(false), recordKind = ref('complaint'), record = ref({}), recordPatch = ref({}), recordSaving = ref(false)
const complaintFormVisible = ref(false), complaintForm = ref({ title: '', content: '', handlerName: '' })
const followUpFormVisible = ref(false), followUpForm = ref({ relatedType: '', relatedId: '', content: '', visitorName: '' })

const editForm = ref({ id: null, name: '', phone: '', email: '', source: '', remark: '', vipLevel: 0 })
const editRules = { name: [{ required: true, message: '请输入客户姓名', trigger: 'blur' }] }

const vipLabel = v => ({ 0: '普通', 1: '银卡', 2: '金卡', 3: '钻石' }[v] || '普通')
const vipTagType = v => ({ 0: 'info', 1: '', 2: 'warning', 3: 'danger' }[v] || 'info')

const statusType = s => ({ pending: 'warning', processing: 'primary', resolved: 'success', closed: 'info', transferred: '' }[s] || 'info')
const statusLabel = s => ({ pending: '待处理', processing: '处理中', resolved: '已解决', closed: '已关闭', transferred: '已转派' }[s] || s)

const complaintStatusType = s => ({ pending: 'warning', processing: 'primary', resolved: 'success', closed: 'info' }[s] || 'info')
const complaintStatusLabel = s => ({ pending: '待处理', processing: '处理中', resolved: '已解决', closed: '已关闭' }[s] || s)
const relatedTypeLabel = t => ({ session: '会话', workorder: '工单', complaint: '投诉' }[t] || '-')

async function load() {
  loading.value = true
  try {
    const r = await getCustomerList({ page: page.value, pageSize: size.value, keyword: keyword.value })
    rows.value = r.data?.records || []
    total.value = r.data?.total || 0
  } catch {
    rows.value = []; total.value = 0
    ElMessage.error('获取客户列表失败')
  } finally { loading.value = false }
}

/**
 * 业务记录统一按「登录账号 ID」落库，与客户档案主键是两套 ID。
 * <p>
 * 会话 / 工单 / 回访 / 投诉的 customer_id 都取自登录态 JWT 的 userId（= sys_user.id），
 * 而客户档案主键 customer.id 是独立的雪花号；两者只有早期「同 ID 建档」的客户
 * （如 ntc：2089937487394725889）才恰好相等，测试客户01/02 则不同
 * （customer.id=2120000000000000001 ↔ sys_user.id=2100000000000000004）。
 * 因此 360° 视图的取数与新建记录都必须用 userId，否则四类记录一律查空。
 * 未绑定登录账号的客户退回档案 id —— 这类客户本就没有登录态产生的业务数据，属自洽降级。
 */
const recordIdOf = row => row?.userId || row?.id

/** 打开客户 360° 详情：四类记录并行加载，互不阻塞 */
async function openDetail(row) {
  current.value = row
  detailVisible.value = true
  activeTab.value = 'sessions'
  sessions.value = []; workOrders.value = []; complaints.value = []; followUps.value = []

  sessionsLoading.value = true
  ordersLoading.value = true
  complaintsLoading.value = true
  followUpsLoading.value = true

  const recordId = recordIdOf(row)
  loadSessions(recordId)
  loadWorkOrders(recordId)
  loadComplaints(recordId)
  loadFollowUps(recordId)
}

async function loadSessions(customerId) {
  try {
    const r = await getCustomerSessions(customerId)
    sessions.value = r.data?.records || r.data || []
  } catch { ElMessage.error('获取历史咨询失败') }
  finally { sessionsLoading.value = false }
}

async function loadWorkOrders(customerId) {
  try {
    const r = await getCustomerWorkOrders(customerId)
    workOrders.value = r.data?.records || r.data || []
  } catch { ElMessage.error('获取历史工单失败') }
  finally { ordersLoading.value = false }
}

async function loadComplaints(customerId) {
  try {
    const r = await getCustomerComplaints(customerId)
    complaints.value = r.data || []
  } catch { ElMessage.error('获取投诉记录失败') }
  finally { complaintsLoading.value = false }
}

async function loadFollowUps(customerId) {
  try {
    const r = await getCustomerFollowUps(customerId)
    followUps.value = r.data || []
  } catch { ElMessage.error('获取回访记录失败') }
  finally { followUpsLoading.value = false }
}

/* ===== 详情查看 ===== */
async function openSession(row) {
  sessionForm.value = { ...row }
  messages.value = []
  sessionVisible.value = true
  messagesLoading.value = true
  try {
    const r = await getSessionMessages(row.sessionId)
    messages.value = r.data || []
  } catch { ElMessage.error('获取聊天记录失败') }
  finally { messagesLoading.value = false }
}

async function openWorkOrder(row) {
  orderDetail.value = {}
  orderVisible.value = true
  orderDetailLoading.value = true
  try {
    const r = await getWorkOrderDetail(row.id)
    orderDetail.value = r.data || {}
  } catch { ElMessage.error('获取工单详情失败') }
  finally { orderDetailLoading.value = false }
}

function openComplaint(row) {
  recordKind.value = 'complaint'
  record.value = { ...row }
  recordPatch.value = { status: row.status, reply: row.reply || '' }
  recordVisible.value = true
}

function openFollowUp(row) {
  recordKind.value = 'followUp'
  record.value = { ...row }
  recordPatch.value = { status: row.status, result: row.result || '', reason: row.reason || '', measure: row.measure || '' }
  recordVisible.value = true
}

async function saveRecord() {
  recordSaving.value = true
  try {
    if (recordKind.value === 'complaint') {
      await updateCustomerComplaint(record.value.id, recordPatch.value)
      ElMessage.success('投诉记录已更新')
    } else {
      await updateCustomerFollowUp(record.value.id, recordPatch.value)
      ElMessage.success('回访记录已更新')
    }
    recordVisible.value = false
    await loadComplaints(recordIdOf(current.value))
    await loadFollowUps(recordIdOf(current.value))
  } catch (e) {
    // 错误已由拦截器处理
  } finally { recordSaving.value = false }
}

function openComplaintForm() {
  complaintForm.value = { title: '', content: '', handlerName: '' }
  complaintFormVisible.value = true
}

async function submitComplaint() {
  if (!complaintForm.value.title || !complaintForm.value.content) {
    ElMessage.warning('请填写投诉标题与内容')
    return
  }
  recordSaving.value = true
  try {
    await addCustomerComplaint(recordIdOf(current.value), complaintForm.value)
    ElMessage.success('投诉记录已创建')
    complaintFormVisible.value = false
    await loadComplaints(recordIdOf(current.value))
  } catch (e) {
    // 错误已由拦截器处理
  } finally { recordSaving.value = false }
}

function openFollowUpForm() {
  followUpForm.value = { relatedType: '', relatedId: '', content: '', reason: '', measure: '', visitorName: '' }
  followUpFormVisible.value = true
}

async function submitFollowUp() {
  if (!followUpForm.value.content) {
    ElMessage.warning('请填写回访内容')
    return
  }
  recordSaving.value = true
  try {
    await addCustomerFollowUp(recordIdOf(current.value), followUpForm.value)
    ElMessage.success('回访记录已创建')
    followUpFormVisible.value = false
    await loadFollowUps(recordIdOf(current.value))
  } catch (e) {
    // 错误已由拦截器处理
  } finally { recordSaving.value = false }
}

function openEdit(row) {
  editForm.value = { id: row.id, name: row.name || '', phone: row.phone || '', email: row.email || '', source: row.source || '', remark: row.remark || '', vipLevel: row.vipLevel ?? 0 }
  editVisible.value = true
}

async function saveEdit() {
  const valid = await editFormRef.value?.validate().catch(() => false)
  if (!valid) return
  editLoading.value = true
  try {
    const { id, ...data } = editForm.value
    await updateCustomer(id, data)
    ElMessage.success('客户信息已更新')
    editVisible.value = false
    await load()
    if (current.value.id === id) current.value = { ...current.value, ...data }
  } catch (error) { ElMessage.error(error.message || '客户信息更新失败') }
  finally { editLoading.value = false }
}

// 重置密码相关（方案B：系统生成临时密码，无需管理员输入）
const resetVisible = ref(false)
const resetLoading = ref(false)
const resetDone = ref(false)
const resetForm = ref({ userId: null, tempPassword: '' })

function openReset(row) {
  if (!row.userId) {
    ElMessage.warning('该客户未关联登录账号，暂时无法重置密码')
    return
  }
  resetForm.value = { userId: row.userId, tempPassword: '' }
  resetDone.value = false
  resetVisible.value = true
}

async function handleResetPassword() {
  resetLoading.value = true
  try {
    const res = await resetCustomerPassword(resetForm.value.userId)
    resetForm.value.tempPassword = res.data || ''
    resetDone.value = true
    ElMessage.success('临时密码已生成，请立即告知客户')
  } catch (e) {
    // 错误已由拦截器处理
  } finally {
    resetLoading.value = false
  }
}

function copyTempPassword() {
  if (resetForm.value.tempPassword) {
    navigator.clipboard?.writeText(resetForm.value.tempPassword)
    ElMessage.success('已复制到剪贴板')
  }
}

onMounted(load)
</script>

<style scoped>
.search-card { margin-bottom: 16px; }
.search-bar { display: flex; gap: 8px; align-items: center; }
.form-tip { font-size: 12px; color: #909399; line-height: 1.5; margin-top: 4px; }

/* 360° 视图：Tab 工具条 */
.tab-toolbar { display: flex; justify-content: flex-end; margin-bottom: 8px; }

/* 会话聊天记录 */
.msg-list { max-height: 380px; overflow-y: auto; padding: 4px 2px; }
.msg-item { margin-bottom: 12px; }
.msg-meta { font-size: 12px; color: #909399; margin-bottom: 4px; }
.msg-item.customer .msg-role { color: #409eff; }
.msg-item.staff .msg-role { color: #67c23a; }
.msg-item.ai .msg-role { color: #e6a23c; }
.msg-body {
  display: inline-block; max-width: 80%; padding: 8px 12px; border-radius: 8px;
  background: #f4f4f5; font-size: 13px; line-height: 1.6; word-break: break-word;
}
.msg-item.customer .msg-body { background: #ecf5ff; }
.msg-item.staff .msg-body { background: #f0f9eb; }
.msg-recalled { color: #909399; font-style: italic; }
.msg-img { display: block; max-width: 200px; margin-top: 6px; border-radius: 6px; }
</style>
