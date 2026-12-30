<template>
  <div class="chat-workbench">
    <!-- 左侧会话列表（可拖拽调宽窄） -->
    <div
      class="session-panel"
      :class="{ collapsed: sessionPanelCollapsed }"
      :style="{ width: sessionPanelCollapsed ? '44px' : sessionPanelWidth + 'px' }"
    >
      <template v-if="!sessionPanelCollapsed">
        <div class="panel-header">
          <span class="panel-title">会话列表</span>
          <div class="panel-header-actions">
            <el-tooltip content="收起会话列表">
              <el-button :icon="Fold" circle size="small" @click="sessionPanelCollapsed = true" />
            </el-tooltip>
            <el-badge :value="newSessionCount" :hidden="newSessionCount === 0">
              <el-button type="primary" size="small" :icon="Plus" circle @click="handleNewSession" />
            </el-badge>
          </div>
        </div>

        <div class="session-search">
          <el-input v-model="sessionKeyword" placeholder="搜索客户" size="small" clearable :prefix-icon="Search" />
        </div>

        <div class="session-list">
          <div
            v-for="session in filteredSessions"
            :key="session.id"
            class="session-item"
            :class="{ active: chatStore.activeSessionId === session.id, 'ai-transfer': session.transferSource === 'ai', 'session-highlight': highlightedSessions.has(session.id) }"
            @click="selectSession(session)"
          >
            <el-badge
              :value="session.unread"
              :hidden="!(session.unread && session.unread > 0)"
              class="session-avatar-badge"
            >
              <el-avatar :size="40" class="session-avatar">
                {{ session.customerName?.charAt(0) || '?' }}
              </el-avatar>
            </el-badge>
            <div class="session-info">
              <div class="session-name-row">
                <div class="session-title">
                  <span class="session-name">{{ session.customerName || '未命名客户' }}</span>
                  <span class="session-short-id">#{{ shortSessionId(session.id) }}</span>
                  <el-tag :type="sessionStatusMeta(session.status).type" size="small">
                    {{ sessionStatusMeta(session.status).label }}
                  </el-tag>
                  <el-tag v-if="session.transferSource === 'ai'" type="info" size="small" effect="plain" class="ai-transfer-tag">
                    AI转人工
                  </el-tag>
                  <el-tag v-if="emotionRiskMap.has(session.id)" type="danger" size="small" effect="dark" class="emotion-risk-tag">
                    情绪风险
                  </el-tag>
                </div>
                <span class="session-time">{{ formatTime(session.lastTime) }}</span>
              </div>
              <div class="session-last-msg text-ellipsis">{{ session.lastMessage || '暂无消息' }}</div>
              <div v-if="isWaiting(session)" class="session-queue-info">
                <span class="session-queue-text">排队中 · 第 {{ waitingPosition(session.id) }} 位 · 已等待 {{ waitMinutes(session) }} 分</span>
                <el-button size="small" type="primary" :disabled="!canAcceptCustomer" @click.stop="handleAcceptSession(session)">接入</el-button>
              </div>
            </div>
          </div>
          <el-empty v-if="filteredSessions.length === 0" description="暂无会话" :image-size="60" />
        </div>
      </template>
      <div v-else class="session-panel-collapsed">
        <el-tooltip content="展开会话列表">
          <el-button :icon="Expand" circle size="small" @click="sessionPanelCollapsed = false" />
        </el-tooltip>
      </div>
    </div>

    <!-- 可拖拽分隔条：左侧会话列表 ↔ 消息区 -->
    <div
      class="panel-resizer"
      :class="{ active: resizingTarget === 'session' }"
      @mousedown="startResize('session', $event)"
    ></div>

    <!-- 中间消息区域 -->
    <div class="message-panel">
      <template v-if="chatStore.activeSession">
        <!-- 顶部信息 -->
        <div class="msg-header">
          <div class="msg-header-info">
            <span class="msg-header-name">{{ chatStore.activeSession.customerName }}</span>
            <el-tag
              v-if="chatStore.activeSession.transferSource === 'ai'"
              type="info"
              size="small"
              effect="plain"
            >
              AI转人工
            </el-tag>
            <el-tag
              :type="sessionStatusMeta(chatStore.activeSession.status).type"
              size="small"
            >
              {{ sessionStatusMeta(chatStore.activeSession.status).label }}
            </el-tag>
          </div>
          <div class="msg-header-actions">
            <el-tooltip content="转接会话">
              <el-button :icon="Sort" circle size="small" :disabled="activeSessionClosed" @click="handleTransfer" />
            </el-tooltip>
            <el-tooltip content="创建工单">
              <el-button :icon="Document" circle size="small" @click="handleCreateOrder" />
            </el-tooltip>
            <el-tooltip v-if="!activeSessionClosed" content="结束会话">
              <el-button :icon="CircleClose" circle size="small" type="danger" @click="handleEndSession" />
            </el-tooltip>
          </div>
        </div>

        <!-- 消息列表 -->
        <div ref="messageListRef" class="message-list">
          <!-- AI 转人工摘要卡：始终可见，客服一眼了解上下文（无需翻完整 AI 记录） -->
          <div
            v-if="chatStore.activeSession?.transferSource === 'ai' && chatStore.activeSession?.transferSummary"
            class="transfer-summary-card"
          >
            <div class="ts-head">
              <el-icon class="ts-icon"><ChatLineSquare /></el-icon>
              <span class="ts-title">AI 转接摘要</span>
            </div>
            <div class="ts-body">{{ chatStore.activeSession.transferSummary }}</div>
          </div>

          <!-- AI历史对话（转人工时展示，可折叠） -->
          <div
            v-if="aiHistoryMessages.length > 0"
            class="ai-history-section"
            :class="{ flash: highlightHistory }"
          >
            <div class="ai-history-head">
              <span class="ai-history-title">AI 对话记录（转人工前）</span>
              <el-button link type="primary" size="small" @click="showAiHistory = !showAiHistory">
                {{ showAiHistory ? '收起' : '展开' }}
              </el-button>
            </div>
            <template v-if="showAiHistory">
              <div class="ai-history-divider">
                <span>以下为 AI 对话记录</span>
              </div>
              <div v-for="msg in aiHistoryMessages" :key="'ai-' + msg.id" :class="['message-row', messageRowClass(msg)]">
                <div :class="['message-bubble', messageSender(msg) === 'customer' ? 'customer' : 'ai']">
                  <div class="message-sender">{{ senderLabel(messageSender(msg)) }}</div>
                  <el-tag v-if="messageSender(msg) === 'ai' && msg.source" size="small" type="info">{{ sourceLabel(msg.source) }}</el-tag>
                  <div class="message-content">
                    <el-image v-if="isImageMessage(msg)" :src="imageSrc(msg)" :preview-src-list="[imageSrc(msg)]" fit="cover" class="message-image" />
                    <span v-else>{{ msg.content }}</span>
                  </div>
                  <div class="message-time">{{ formatTime(msg.timestamp) }}</div>
                </div>
              </div>
            </template>
          </div>

          <!-- 当前对话消息 -->
          <div v-for="msg in chatStore.currentMessages" :key="msg.id" :class="['message-row', messageRowClass(msg)]">
              <div :class="['message-bubble', messageSender(msg) === 'staff' ? 'staff' : messageSender(msg) === 'ai' ? 'ai' : 'customer']">
                <div class="message-sender">{{ senderLabel(messageSender(msg)) }}</div>
                <el-tag v-if="messageSender(msg) === 'ai' && msg.source" size="small" type="info">{{ sourceLabel(msg.source) }}</el-tag>
                <div class="message-content" :class="{ recalled: msg.recalled }">
                  <template v-if="msg.recalled">消息已撤回</template>
                  <el-image v-else-if="isImageMessage(msg)" :src="imageSrc(msg)" :preview-src-list="[imageSrc(msg)]" fit="cover" class="message-image" />
                  <span v-else>{{ msg.content }}</span>
                </div>
                <div v-if="canRecallMessage(msg)" class="message-actions">
                  <el-button link type="warning" size="small" @click.stop="recallStaffMessage(msg)">撤回</el-button>
                </div>
              <div class="message-meta">
                <span class="message-time">{{ formatTime(msg.timestamp) }}</span>
                <!-- 已读回执：只对「我发出的消息」展示，未读/已读由服务端 read_status 决定 -->
                <span
                  v-if="readReceiptText(msg)"
                  class="read-receipt"
                  :class="{ 'is-read': isMessageRead(msg) }"
                >{{ readReceiptText(msg) }}</span>
              </div>
            </div>
          </div>

          <div v-if="chatStore.currentMessages.length === 0 && aiHistoryMessages.length === 0" class="empty-messages">
            <el-empty description="暂无消息，请开始对话" :image-size="80" />
          </div>
          <div v-if="activeSessionClosed" class="closed-session-notice">
            会话已结束，无法继续发送消息
          </div>
        </div>

        <!-- 快捷回复（话术库）：支持关键词检索，点击话术直接发送；Shift/Ctrl+点击则只填入输入框 -->
        <div v-if="showQuickReplies && !activeSessionClosed" class="quick-reply-bar">
          <div class="quick-reply-head">
            <span class="quick-reply-label">话术库：</span>
            <el-input
              v-model="quickReplyKeyword"
              size="small"
              clearable
              placeholder="输入关键词搜索话术"
              style="width: 200px"
            />
            <span class="quick-reply-hint">点击话术直接发送（Shift+点击可先填入再修改）</span>
            <el-button size="small" link :disabled="activeSessionClosed" @click="showQuickReplies = false">收起</el-button>
          </div>
          <div class="quick-reply-list">
            <el-button
              v-for="qr in filteredQuickReplies"
              :key="qr.id"
              size="small"
              round
              :disabled="activeSessionClosed"
              :title="qr.content"
              @click="useQuickReply(qr, $event)"
            >
              {{ qr.title }}
            </el-button>
            <span v-if="filteredQuickReplies.length === 0" class="quick-reply-hint">没有匹配的话术</span>
          </div>
        </div>

        <!-- 输入区域 -->
        <div class="input-area">
          <div class="input-toolbar">
            <el-button :icon="ChatLineSquare" size="small" text :disabled="activeSessionClosed" @click="showQuickReplies = !showQuickReplies" />
            <el-button :icon="Picture" size="small" text :loading="uploading" :disabled="activeSessionClosed" @click="triggerImagePicker" title="发送图片">图片</el-button>
            <el-switch
              v-model="internalMode"
              size="small"
              :disabled="activeSessionClosed"
              active-text="内部备注"
              inline-prompt
              style="margin-left:8px"
            />
            <span class="internal-hint">开启后发送的内容仅客服可见，客户看不到</span>
            <input ref="imageInput" type="file" accept="image/*" style="display:none" @change="onImageSelected" />
          </div>
          <div class="input-main">
            <el-input
              ref="inputRef"
              v-model="inputMessage"
              type="textarea"
              :rows="3"
              placeholder="输入消息，Enter 发送，Shift+Enter 换行"
              resize="none"
              :disabled="activeSessionClosed"
              @keydown="handleInputKeydown"
            />
          </div>
          <div class="input-actions">
            <el-button type="primary" :icon="Promotion" @click="handleSend" :disabled="activeSessionClosed || !inputMessage.trim()">
              发送
            </el-button>
          </div>
        </div>
      </template>

      <!-- 未选择会话 -->
      <div v-else class="no-session">
        <template v-if="waitingForNewSession">
          <div class="waiting-state">
            <el-icon class="waiting-icon is-loading" :size="48"><Loading /></el-icon>
            <p class="waiting-text">等待新客户接入...</p>
            <p class="waiting-hint">客户发起咨询后将自动出现在会话列表中</p>
            <el-button size="small" text @click="waitingForNewSession = false">取消等待</el-button>
          </div>
        </template>
        <template v-else>
          <el-empty description="请选择一个会话开始对话" :image-size="120">
            <el-button type="primary" :disabled="!canAcceptCustomer" @click="handleNewSession">接待新客户</el-button>
          </el-empty>
        </template>
      </div>
    </div>

    <!-- 可拖拽分隔条：消息区 ↔ 右侧客户信息 -->
    <div
      class="panel-resizer"
      :class="{ active: resizingTarget === 'customer' }"
      @mousedown="startResize('customer', $event)"
    ></div>

    <!-- 右侧客户信息（可拖拽调宽窄） -->
    <div
      class="customer-panel"
      v-if="chatStore.activeSession"
      :class="{ collapsed: customerPanelCollapsed }"
      :style="{ width: customerPanelCollapsed ? '44px' : customerPanelWidth + 'px' }"
    >
      <template v-if="!customerPanelCollapsed">
        <div class="panel-header">
          <span class="panel-title">客户信息</span>
          <div class="panel-header-actions">
            <el-tooltip content="收起客户信息（腾出消息区空间）">
              <el-button :icon="Fold" circle size="small" @click="customerPanelCollapsed = true" />
            </el-tooltip>
          </div>
        </div>

      <div class="customer-detail">
        <el-avatar :size="64" class="customer-avatar">
          {{ chatStore.activeSession.customerName?.charAt(0) || '?' }}
        </el-avatar>
        <h3 class="customer-name">{{ chatStore.activeSession.customerName }}</h3>

        <el-descriptions :column="1" size="small" class="customer-desc">
          <el-descriptions-item label="手机">{{ customerInfo.phone || '-' }}</el-descriptions-item>
          <el-descriptions-item label="邮箱">{{ customerInfo.email || '-' }}</el-descriptions-item>
          <el-descriptions-item label="VIP等级">
            <el-tag type="warning" size="small">{{ customerInfo.level || '普通' }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="会话次数">{{ customerInfo.totalSessions || 0 }}</el-descriptions-item>
          <el-descriptions-item label="上次来访">{{ customerInfo.lastVisit || '-' }}</el-descriptions-item>
        </el-descriptions>

        <div class="customer-tags" v-if="customerInfo.tags?.length">
          <el-tag v-for="tag in customerInfo.tags" :key="tag" size="small" type="info" style="margin-right: 4px">
            {{ tag }}
          </el-tag>
        </div>

        <el-divider />

        <div class="customer-recent-orders">
          <h4 class="sub-title">最近工单</h4>
          <div v-loading="recentOrdersLoading" element-loading-text="加载中..." class="recent-orders-wrap">
            <div v-if="sortedRecentOrders.length" class="recent-orders-list">
              <el-card
                v-for="order in sortedRecentOrders"
                :key="order.id"
                class="recent-order-card"
                :class="{ 'is-current-session': isOrderOfCurrentSession(order) }"
                shadow="never"
              >
                <template #header>
                  <div class="order-card-header">
                    <div class="order-title-row">
                      <el-link type="primary" :underline="false" size="small" @click="openOrderDetail(order.id)">
                        {{ order.title || order.description || '未命名工单' }}
                      </el-link>
                      <el-tag v-if="isOrderOfCurrentSession(order)" type="success" size="small" effect="dark">当前会话</el-tag>
                      <el-tag :type="orderStatusMeta(order.status).type" size="small">
                        {{ orderStatusMeta(order.status).label }}
                      </el-tag>
                    </div>
                    <div class="order-card-meta">
                      <span>会话 {{ shortSessionId(order.relatedChatId || order.sessionId || order.chatSessionId) }}</span>
                      <span>{{ formatDateTime(order.createdAt || order.createTime) }}</span>
                      <span>{{ channelLabel(order.channel || order.source) }}</span>
                    </div>
                  </div>
                </template>
                <div class="order-card-actions">
                  <el-button link type="primary" size="small" @click="openOrderDetail(order.id)">查看详情</el-button>
                  <el-button link type="primary" size="small" @click="goToOrder(order.id)">去处理</el-button>
                </div>
              </el-card>
            </div>
            <el-empty v-else-if="!recentOrdersLoading" description="暂无工单" :image-size="40" />
          </div>
        </div>

        <!-- 工单详情抽屉 -->
        <el-drawer v-model="orderDetailVisible" title="工单详情" size="420px" direction="rtl" append-to-body>
          <div v-loading="orderDetailLoading" element-loading-text="加载中..." class="order-detail-loading">
            <div v-if="orderDetail" class="order-detail">
              <el-descriptions :column="1" border>
                <el-descriptions-item label="工单标题">{{ orderDetail.title || orderDetail.description || '未命名工单' }}</el-descriptions-item>
                <el-descriptions-item label="状态">
                  <el-tag :type="orderStatusMeta(orderDetail.status).type" size="small">{{ orderStatusMeta(orderDetail.status).label }}</el-tag>
                </el-descriptions-item>
                <el-descriptions-item label="优先级">{{ priorityLabel(orderDetail.priority) }}</el-descriptions-item>
                <el-descriptions-item label="客户">{{ orderDetail.customerName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="处理人">{{ orderDetail.assignedTo || orderDetail.handler || '-' }}</el-descriptions-item>
                <el-descriptions-item label="关联会话">{{ shortSessionId(orderDetail.relatedChatId || orderDetail.sessionId) || '-' }}</el-descriptions-item>
                <el-descriptions-item label="渠道">{{ channelLabel(orderDetail.channel || orderDetail.source) }}</el-descriptions-item>
                <el-descriptions-item label="创建时间">{{ formatDateTime(orderDetail.createdAt || orderDetail.createTime) }}</el-descriptions-item>
                <el-descriptions-item label="描述">{{ orderDetail.description || orderDetail.content || '无' }}</el-descriptions-item>
              </el-descriptions>
              <div class="order-detail-footer">
                <el-button type="primary" @click="goToOrder(orderDetail.id)">去处理</el-button>
              </div>
            </div>
            <el-empty v-else-if="!orderDetailLoading" description="未获取到工单详情" />
          </div>
        </el-drawer>
      </div>
      </template>
      <div v-else class="customer-panel-collapsed">
        <el-tooltip content="展开客户信息" placement="left">
          <el-button :icon="Expand" circle size="small" @click="customerPanelCollapsed = false" />
        </el-tooltip>
      </div>
    </div>

    <!-- 转接会话对话框 -->
    <el-dialog v-model="showTransferDialog" title="转接会话" width="420px">
      <el-form label-width="90px">
        <el-form-item label="当前客户">
          <span>{{ chatStore.activeSession?.customerName || '-' }}</span>
        </el-form-item>
        <el-form-item label="转接给">
          <el-select v-model="selectedStaffId" placeholder="请选择可接待的客服" style="width: 100%">
            <el-option
              v-for="staff in availableStaff"
              :key="staff.id"
              :label="`${staff.name || staff.realName} (${staff.currentSessionCount ?? 0}/${staff.maxSessionCount ?? 0})`"
              :value="staff.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="交接说明">
          <el-input
            v-model="transferNote"
            type="textarea"
            :rows="3"
            maxlength="300"
            show-word-limit
            placeholder="选填：客户诉求与已处理情况，将以「内部备注」写入会话（客户不可见）"
          />
        </el-form-item>
      </el-form>
      <el-empty v-if="availableStaff.length === 0" description="当前无空闲客服可接待" :image-size="60" />
      <template #footer>
        <el-button @click="showTransferDialog = false">取消</el-button>
        <el-button type="primary" :disabled="!selectedStaffId" @click="confirmTransfer">确认转接</el-button>
      </template>
    </el-dialog>

    <!-- AI 自动转人工确认弹窗 -->
    <el-dialog
      v-model="aiTransferConfirm.visible"
      title="AI 转人工确认"
      width="420px"
      :close-on-click-modal="false"
      @close="aiTransferConfirm.visible = false"
    >
      <div v-if="aiTransferConfirm.session" class="ai-transfer-confirm">
        <p>AI 建议将会话移交人工，是否接入该访客？</p>
        <p class="confirm-customer">
          客户：{{ aiTransferConfirm.session.customerName }}
          <span class="confirm-short-id">#{{ shortSessionId(aiTransferConfirm.session.sessionId) }}</span>
        </p>
        <p class="confirm-tip">确认接入后，该访客将进入与您的人工对话；拒绝后访客继续排队等待其他空闲客服。</p>
      </div>
      <template #footer>
        <el-button @click="rejectAiTransfer">拒绝移交，访客继续排队</el-button>
        <el-button type="primary" :disabled="!canAcceptCustomer" @click="acceptAiTransfer">确认接入</el-button>
      </template>
    </el-dialog>

    </div>
</template>

<script setup>
import { ref, computed, watch, nextTick, onMounted, onUnmounted, reactive, h } from 'vue'
import {
  Search, Plus, Sort, Document, CircleClose,
  ChatLineSquare, Promotion, Fold, Expand, Loading, Picture
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { useRouter } from 'vue-router'
import { useChatStore } from '@/stores/chat'
import { useUserStore } from '@/stores/user'
import { createChatWebSocket } from '@/utils/websocket'
import { getSessionList, getSessionMessages, endSession, getQuickReplies, recallMessage, markSessionRead, sendMessage, transferSession, acceptSession, getWaitingQueue, confirmAiTransfer, uploadChatImage, sendInternalNote } from '@/api/chat'
import { createWorkOrder, getWorkOrderList, getWorkOrderDetail } from '@/api/workorder'
import { getCustomerDetail } from '@/api/customer'
import { getOnlineStaff, getStaffByUserId, updateOnlineStatus } from '@/api/staff'

const chatStore = useChatStore()
const userStore = useUserStore()
const router = useRouter()

// localStorage 偏好读写：面板收起态 / 宽度，刷新后保持。
function readPref(key, fallback) {
  try {
    const raw = localStorage.getItem(key)
    return raw === null ? fallback : raw
  } catch (e) {
    return fallback
  }
}
function useCollapsedPref(key, fallback) {
  const r = ref(readPref(key, fallback ? '1' : '0') === '1')
  watch(r, (val) => {
    try { localStorage.setItem(key, val ? '1' : '0') } catch (e) {}
  })
  return r
}
function useWidthPref(key, fallback) {
  let n = parseInt(readPref(key, String(fallback)), 10)
  if (!Number.isFinite(n)) n = fallback
  n = Math.min(SPLITTER_MAX, Math.max(SPLITTER_MIN, n))
  const r = ref(n)
  watch(r, (val) => {
    try { localStorage.setItem(key, String(val)) } catch (e) {}
  })
  return r
}

const sessionKeyword = ref('')
const inputMessage = ref('')
/** 内部备注模式：发送的消息仅客服可见（#7 转接协同） */
const internalMode = ref(false)
const showQuickReplies = ref(true)
const newSessionCount = ref(0)
// AI 转人工会话的非阻塞提示：横幅默认展开（可折叠），新会话呼吸高亮 + 轻提示
const showAiHistory = ref(true)
const highlightedSessions = reactive(new Set())
const seenAiTransferIds = new Set()
let watchEnabled = false
const sessionPanelCollapsed = ref(false)
// 用户要求：工作台面板默认收起，进入页面更紧凑。客户信息面板默认收起，
// 需要时再展开；刷新后仍保持上次选择（存 localStorage）。
const customerPanelCollapsed = useCollapsedPref('scs_customer_panel_collapsed', true)
const waitingForNewSession = ref(false)
const messageListRef = ref(null)
const inputRef = ref(null)
const imageInput = ref(null)
const uploading = ref(false)

// 面板宽度可拖拽调整：会话列表 / 客户信息面板宽度存 localStorage，刷新保持。
const SPLITTER_MIN = 200
const SPLITTER_MAX = 480
const sessionPanelWidth = useWidthPref('scs_session_panel_width', 260)
const customerPanelWidth = useWidthPref('scs_customer_panel_width', 240)
let resizingTarget = null
let resizeStartX = 0
let resizeStartWidth = 0

function startResize(target, e) {
  resizingTarget = target
  resizeStartX = e.clientX
  resizeStartWidth = target === 'session' ? sessionPanelWidth.value : customerPanelWidth.value
  document.addEventListener('mousemove', onResizeMove)
  document.addEventListener('mouseup', stopResize)
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
}
function onResizeMove(e) {
  if (!resizingTarget) return
  const dx = e.clientX - resizeStartX
  const next = Math.min(SPLITTER_MAX, Math.max(SPLITTER_MIN, resizeStartWidth + dx))
  if (resizingTarget === 'session') sessionPanelWidth.value = next
  else customerPanelWidth.value = Math.min(SPLITTER_MAX, Math.max(SPLITTER_MIN, resizeStartWidth - dx))
}
function stopResize() {
  resizingTarget = null
  document.removeEventListener('mousemove', onResizeMove)
  document.removeEventListener('mouseup', stopResize)
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
}

let wsClient = null
let sessionRefreshTimer = null
// 打开 AI 转人工会话时，给「AI 对话记录（转人工前）」横幅加 3 秒脉冲提示，
// 让客服明确知道「这里有上下文」。用 nextTick 重新加 class 触发动画。
let highlightHistoryTimer = null
const highlightHistory = ref(false)

// 自动分配路径下没有 WebSocket 事件，靠轮询 refreshSessions 发现新会话。
// 这里检测「新出现的 AI 转人工且已分配(ACTIVE)」会话：列表项呼吸高亮 + 一条非阻塞轻提示，
// 绝不自动切换客服正在处理的会话（避免打断）。watchEnabled 在初始加载完成后才开启，
// 已存在的 AI 转人工会话先预填进 seenAiTransferIds，不会一进页面弹一堆提示。
watch(
  () => chatStore.sessions,
  (list) => {
    if (!watchEnabled) return
    for (const s of list || []) {
      const isAiTransfer = String(s.transferSource || '').toLowerCase() === 'ai'
      const isActive = String(s.status || '').toUpperCase() === 'ACTIVE'
      if (isAiTransfer && isActive && !seenAiTransferIds.has(s.id)) {
        seenAiTransferIds.add(s.id)
        highlightedSessions.add(s.id)
        setTimeout(() => highlightedSessions.delete(s.id), 4000)
        ElMessage.info(`AI 转来新客户 ${s.customerName || ''}，已在列表中标记`)
      }
    }
  }
)

const showTransferDialog = ref(false)
/** 转接说明：随转接写入一条内部备注，便于接手的客服了解上下文 */
const transferNote = ref('')
const availableStaff = ref([])
const selectedStaffId = ref(null)

const aiHistoryMessages = ref([])
const quickReplies = ref([])
/** 话术库关键词（本地过滤：命中标题/内容/标签） */
const quickReplyKeyword = ref('')
const filteredQuickReplies = computed(() => {
  const kw = quickReplyKeyword.value.trim().toLowerCase()
  if (!kw) return quickReplies.value
  return quickReplies.value.filter(qr =>
    [qr.title, qr.content, qr.tag, qr.keywords]
      .some(field => field && String(field).toLowerCase().includes(kw))
  )
})

const customerInfo = ref({})
const staffProfile = ref(null)
const canAcceptCustomer = computed(() => staffProfile.value?.onlineStatus === 'online')

const recentOrders = ref([])
const recentOrdersLoading = ref(false)
const orderDetailVisible = ref(false)
const orderDetail = ref(null)
const orderDetailLoading = ref(false)

const activeSessionClosed = computed(() => String(chatStore.activeSession?.status || '').toUpperCase() === 'CLOSED')

const statusMeta = {
  WAITING: { label: '排队中', type: 'warning', order: 0 },
  ACTIVE: { label: '接待中', type: 'success', order: 1 },
  CLOSED: { label: '已结束', type: 'info', order: 2 }
}

const orderStatusMetaMap = {
  PENDING: { label: '待处理', type: 'warning' },
  PROCESSING: { label: '处理中', type: 'primary' },
  TRANSFERRED: { label: '已转派', type: 'primary' },
  RESOLVED: { label: '已解决', type: 'success' },
  CLOSED: { label: '已关闭', type: 'info' }
}

function sessionStatusMeta(status) {
  return statusMeta[String(status || '').toUpperCase()] || { label: '未知状态', type: 'info', order: 3 }
}

function orderStatusMeta(status) {
  return orderStatusMetaMap[String(status || '').toUpperCase()] || { label: status || '未知状态', type: 'info' }
}

function shortSessionId(value) {
  const text = String(value ?? '')
  return text ? text.slice(-6) : '-'
}

function formatDateTime(timestamp) {
  if (!timestamp) return '-'
  const date = new Date(timestamp)
  if (Number.isNaN(date.getTime())) return String(timestamp)
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')} ${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}

function channelLabel(channel) {
  const key = String(channel || '').toUpperCase()
  return { AI_TRANSFER: 'AI转人工', DIRECT: '直接接入', WEB: '网页', APP: 'APP', WECHAT: '微信' }[key] || channel || '未知渠道'
}

// 优先级中文映射
function priorityLabel(priority) {
  const key = String(priority || '').toUpperCase()
  return { HIGH: '高', URGENT: '紧急', MEDIUM: '中', LOW: '低' }[key] || priority || '未知'
}

// 关联当前会话的工单置顶
const sortedRecentOrders = computed(() => {
  const activeId = chatStore.activeSessionId
  return [...recentOrders.value].sort((a, b) => {
    const aCur = (a.relatedChatId || a.sessionId || a.chatSessionId) === activeId ? 1 : 0
    const bCur = (b.relatedChatId || b.sessionId || b.chatSessionId) === activeId ? 1 : 0
    return bCur - aCur
  })
})

// 判断工单是否属于当前聊天会话
function isOrderOfCurrentSession(order) {
  const activeId = chatStore.activeSessionId
  return !!activeId && (order.relatedChatId || order.sessionId || order.chatSessionId) === activeId
}

// 打开工单详情抽屉
async function openOrderDetail(id) {
  orderDetailVisible.value = true
  orderDetailLoading.value = true
  orderDetail.value = null
  try {
    const res = await getWorkOrderDetail(id)
    orderDetail.value = res.data || null
  } catch (e) {
    ElMessage.error('获取工单详情失败')
  } finally {
    orderDetailLoading.value = false
  }
}

// 跳转到工单详情页处理
function goToOrder(id) {
  router.push({ name: 'WorkOrderDetail', params: { id } })
}

// 消息接口历史上同时使用 sender 和 senderType，统一后再决定气泡位置。
function messageSender(message) {
  return String(message?.sender || message?.senderType || '').toLowerCase()
}

function messageRowClass(message) {
  if (String(message.contentType || '').toLowerCase() === 'internal') return 'message-row--internal'
  return messageSender(message) === 'staff' ? 'message-row--staff' : 'message-row--left'
}

function senderLabel(sender) {
  const type = String(sender || '').toLowerCase()
  return type === 'staff' ? '我' : type === 'ai' ? 'AI 助手' : '客户'
}

// 过滤会话列表
const filteredSessions = computed(() => {
  const keyword = sessionKeyword.value.toLowerCase()
  return chatStore.sessions
    .filter(s => !keyword || s.customerName?.toLowerCase().includes(keyword))
    .slice()
    .sort((a, b) => {
      const statusDiff = sessionStatusMeta(a.status).order - sessionStatusMeta(b.status).order
      if (statusDiff !== 0) return statusDiff
      return new Date(b.lastTime || 0).getTime() - new Date(a.lastTime || 0).getTime()
    })
})

// 排队中的会话（按进入排队时间升序），用于显示客户排第几位
const waitingQueue = computed(() => {
  return chatStore.sessions
    .filter(s => String(s.status || '').toUpperCase() === 'WAITING')
    .slice()
    .sort((a, b) => new Date(a.queuedAt || a.startTime || 0).getTime() - new Date(b.queuedAt || b.startTime || 0).getTime())
})
function isWaiting(session) {
  return String(session.status || '').toUpperCase() === 'WAITING'
}
function waitingPosition(id) {
  const idx = waitingQueue.value.findIndex(s => s.id === id)
  return idx >= 0 ? idx + 1 : '-'
}
function waitMinutes(session) {
  const base = session.queuedAt || session.startTime
  if (!base) return 0
  return Math.max(0, Math.floor((Date.now() - new Date(base).getTime()) / 60000))
}
async function handleAcceptSession(session) {
  if (!canAcceptCustomer.value) {
    ElMessage.warning('您当前不是空闲状态，无法接待新客户')
    return
  }
  const staffId = currentStaffId()
  const staffName = userStore.userInfo?.realName || userStore.userInfo?.name || userStore.userInfo?.username || ''
  try {
    await acceptSession(session.id, staffId, staffName)
    chatStore.updateSessionStatus(session.id, 'ACTIVE')
    ElMessage.success(`已接入客户 ${session.customerName}`)
    selectSession(session)
  } catch (e) {
    ElMessage.error(e.message || '接入失败，请重试')
  }
}

function formatTime(timestamp) {
  if (!timestamp) return ''
  const date = new Date(timestamp)
  if (Number.isNaN(date.getTime())) return String(timestamp)
  const now = new Date()
  if (date.toDateString() === now.toDateString()) {
    return `${date.getHours().toString().padStart(2, '0')}:${date.getMinutes().toString().padStart(2, '0')}`
  }
  return `${date.getMonth() + 1}/${date.getDate()} ${date.getHours().toString().padStart(2, '0')}:${date.getMinutes().toString().padStart(2, '0')}`
}

// 选择会话
async function selectSession(session) {
  chatStore.setActiveSession(session.id)
  inputMessage.value = ''
  showQuickReplies.value = String(session.status || '').toUpperCase() !== 'CLOSED'
  await loadCustomerContext(session)

if (wsClient && wsClient.getReadyState() === WebSocket.OPEN) {
    wsClient.send({ type: 'JOIN', sessionId: session.id, timestamp: Date.now() })
  }

  // 转人工会话：以「第一条人工消息」为界，之前的是 AI 对话记录（转人工前），之后是人工对话。
  // 这样 AI 阶段客户与 AI 的对话集中在可折叠区，不与人工介入后的消息混在一起。
  aiHistoryMessages.value = []
  await applySessionHistory(session)

  // 打开 AI 转人工会话时，给「AI 对话记录（转人工前）」横幅加 3 秒脉冲，
  // 让客服明确知道「这里有上下文要看」。比仅列表项呼吸更有信息价值。
  if (String(session.transferSource || '').toLowerCase() === 'ai' && aiHistoryMessages.value.length > 0) {
    highlightHistory.value = false
    if (highlightHistoryTimer) clearTimeout(highlightHistoryTimer)
    await nextTick()
    highlightHistory.value = true
    highlightHistoryTimer = setTimeout(() => {
      highlightHistory.value = false
      highlightHistoryTimer = null
    }, 3000)
  } else {
    highlightHistory.value = false
  }

  scrollToBottom()
}

/**
 * 拉取某会话的历史消息并写入展示区（含 AI 转人工会话的「转人工前」分段）。
 *
 * <p>统一走 store 的合并语义（syncHistoryMessages）而非整体替换：
 * 重新同步时本地可能已有乐观发送、尚未落库的消息，整体替换会把它们抹掉。
 * 首次打开会话时本地为空，合并结果就等于服务端历史，行为与替换一致。
 */
async function applySessionHistory(session) {
  try {
    const res = await getSessionMessages(session.id)
    const all = res.data || []
    if (String(session.transferSource || '').toLowerCase() === 'ai') {
      const firstStaffIdx = all.findIndex(m => String(m.sender || m.senderType || '').toLowerCase() === 'staff')
      if (firstStaffIdx === -1) {
        // 人工还没发言：全部作为 AI 历史展示
        aiHistoryMessages.value = all
        chatStore.syncHistoryMessages(session.id, [])
      } else {
        aiHistoryMessages.value = all.slice(0, firstStaffIdx)
        chatStore.syncHistoryMessages(session.id, all.slice(firstStaffIdx))
      }
    } else {
      chatStore.syncHistoryMessages(session.id, all)
    }
  } catch (e) {
    // 保持本地已有消息，避免一次网络抖动把界面清空
  }
}

/**
 * 补同步当前会话消息。
 *
 * <p>必须存在的兜底：浏览器会把后台标签页的 WebSocket 节流甚至挂起，期间的推送整体丢失，
 * 而 WS 自动重连只重新 JOIN、不会补历史 —— 结果就是客服切回来发现「消息没同步」、
 * 也收不到对方的已读回执。WS 重连成功与页面重新可见时都走一次本方法，靠历史接口补齐。
 */
async function resyncActiveSessionMessages() {
  const session = chatStore.activeSession
  if (!session || activeSessionClosed.value) return
  await applySessionHistory(session)
  scrollToBottom()
}

async function loadCustomerContext(session) {
  const customerId = session.customerId || session.customer?.id
  customerInfo.value = {}
  recentOrders.value = []
  if (!customerId) {
    // 未绑定客户的会话静默降级，不弹错误
    return
  }
  recentOrdersLoading.value = true
  const results = await Promise.allSettled([
    getCustomerDetail(customerId),
    getWorkOrderList({ customerId, current: 1, size: 10 })
  ])
  recentOrdersLoading.value = false
  if (results[0].status === 'fulfilled') customerInfo.value = results[0].value.data || {}
  if (results[1].status === 'fulfilled') recentOrders.value = results[1].value.data?.records || []
  else ElMessage.error('获取客户历史工单失败')
}

// 新建会话：从人工排队队列中取队首（等待最久的）访客接入
async function handleNewSession() {
  if (!canAcceptCustomer.value) {
    ElMessage.warning('您当前不是空闲状态，无法接待新客户')
    return
  }
  const top = waitingQueue.value[0]
  if (!top) {
    ElMessage.info('当前没有正在排队的客户')
    return
  }
  await handleAcceptSession(top)
}

// AI 自动转人工确认弹窗状态
const aiTransferConfirm = reactive({ visible: false, session: null, targetStaffId: null })

async function acceptAiTransfer() {
  const sess = aiTransferConfirm.session
  if (!sess) return
  try {
    await confirmAiTransfer(
      sess.sessionId,
      staffProfile.value?.id,
      userStore.userInfo?.realName || userStore.userInfo?.username || '',
      true
    )
    ElMessage.success('已接入该客户')
    aiTransferConfirm.visible = false
    refreshSessions()
    selectSession({ id: sess.sessionId, ...sess })
  } catch (e) {
    ElMessage.error(e.message || '接入失败，请重试')
  }
}

async function rejectAiTransfer() {
  const sess = aiTransferConfirm.session
  if (!sess) return
  try {
    await confirmAiTransfer(
      sess.sessionId,
      staffProfile.value?.id,
      userStore.userInfo?.realName || userStore.userInfo?.username || '',
      false
    )
    ElMessage.info('已拒绝移交，访客继续排队')
  } catch (e) {
    ElMessage.error(e.message || '操作失败，请重试')
  } finally {
    aiTransferConfirm.visible = false
  }
}

// 使用快捷回复
/**
 * 点击话术：默认「直接发送」，省掉"填进去再点发送"的一步；
 * 按住 Shift / Ctrl 点击则只填入输入框（需要补充或修改话术时用）。
 * 兼容旧调用（第二个参数缺失时按直接发送处理，传入字符串内容同样支持）。
 */
function useQuickReply(qr, event) {
  if (activeSessionClosed.value) return
  const content = typeof qr === 'string' ? qr : (qr?.content || '')
  if (!content) return

  const onlyFill = !!(event && (event.shiftKey || event.ctrlKey))
  if (onlyFill) {
    inputMessage.value = content
    nextTick(() => inputRef.value?.focus())
    return
  }

  // 直接发送：复用统一发送入口，保证内部备注模式、WS/HTTP 降级等逻辑一致
  inputMessage.value = content
  nextTick(() => handleSend())
}

async function handleSend() {
  if (activeSessionClosed.value || !inputMessage.value.trim() || !chatStore.activeSessionId) return

  const content = inputMessage.value.trim()

  // 内部备注模式：仅客服可见，不推送给客户（#7 转接协同）
  if (internalMode.value) {
    inputMessage.value = ''
    const sessionId = chatStore.activeSessionId
    try {
      const res = await sendInternalNote(sessionId, content, staffProfile.value?.id)
      chatStore.addMessage(sessionId, {
        id: res?.data?.id || `internal-${Date.now()}`,
        senderType: 'staff',
        content,
        contentType: 'internal',
        internal: true,
        createTime: new Date().toISOString()
      })
      ElMessage.success('内部备注已添加（客户不可见）')
    } catch (e) {
      ElMessage.error('内部备注发送失败')
    }
    return
  }

  inputMessage.value = ''

  const staffId = userStore.userInfo?.userId ?? userStore.userInfo?.id
  const staffName = userStore.userInfo?.realName || userStore.userInfo?.name || userStore.userInfo?.username || ''

if (wsClient && wsClient.getReadyState() === WebSocket.OPEN) {
    wsClient.send({
      type: 'CHAT',
      sessionId: chatStore.activeSessionId,
      content: content,
      senderType: 'staff',
      senderId: staffId,
      from: staffId,
      staffName,
      timestamp: Date.now()
    })
    scrollToBottom()
    return
  }

  const localId = `local-${Date.now()}-${Math.random()}`
  chatStore.addMessage(chatStore.activeSessionId, {
     id: localId,
     content: content,
     sender: 'staff',
     senderId: staffId,
     timestamp: Date.now()
   })
  try {
    const result = await sendMessage({
      sessionId: chatStore.activeSessionId,
      content: content,
      senderType: 'staff',
      senderId: staffId,
      staffName
    })
    if (result.data) {
      chatStore.updateMessage(chatStore.activeSessionId, localId, {
        ...result.data,
        id: result.data.id,
        sender: 'staff',
        senderId: result.data.senderId || staffId,
        timestamp: result.data.createTime || Date.now(),
        pending: false
      })
    }
  } catch (e) {
    chatStore.removeMessage(chatStore.activeSessionId, localId)
    ElMessage.error('消息发送失败')
  }

  scrollToBottom()
}

function handleInputKeydown(e) {
  if (activeSessionClosed.value) return
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    handleSend()
  }
}

// 是否为图片消息
function isImageMessage(message) {
  if (!message) return false
  if (message.contentType === 'IMAGE') return true
  return !message.content && !!message.mediaUrl
}
// 图片访问 URL（content 与 mediaUrl 任一即可）
function imageSrc(message) {
  return message.content || message.mediaUrl
}

function triggerImagePicker() {
  if (activeSessionClosed.value || !chatStore.activeSessionId) return
  imageInput.value?.click()
}
async function onImageSelected(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  await sendImage(file)
}
async function sendImage(file) {
  if (activeSessionClosed.value || !chatStore.activeSessionId || uploading.value) return
  uploading.value = true
  try {
    const res = await uploadChatImage(file)
    const url = res.data?.url
    if (!url) throw new Error('上传未返回图片地址')
    const sessionId = chatStore.activeSessionId
    const staffId = userStore.userInfo?.userId ?? userStore.userInfo?.id
    const staffName = userStore.userInfo?.realName || userStore.userInfo?.name || userStore.userInfo?.username || ''
    const localId = `local-${Date.now()}-${Math.random()}`
    chatStore.addMessage(sessionId, {
      id: localId, content: url, contentType: 'IMAGE', mediaUrl: url,
      sender: 'staff', senderId: staffId, timestamp: Date.now()
    })
    if (wsClient && wsClient.getReadyState() === WebSocket.OPEN) {
      wsClient.send({
        type: 'CHAT', sessionId, content: url, contentType: 'IMAGE', mediaUrl: url,
        senderType: 'staff', senderId: staffId, from: staffId, staffName, timestamp: Date.now()
      })
      scrollToBottom()
      return
    }
    try {
      const result = await sendMessage({ sessionId, content: url, contentType: 'IMAGE', mediaUrl: url, senderType: 'staff', senderId: staffId, staffName })
      if (result.data) {
        chatStore.updateMessage(sessionId, localId, {
          ...result.data, id: result.data.id, sender: 'staff',
          senderId: result.data.senderId || staffId, timestamp: result.data.createTime || Date.now(), pending: false
        })
      }
    } catch (e) {
      chatStore.removeMessage(sessionId, localId)
      ElMessage.error('图片消息发送失败')
    }
    scrollToBottom()
  } catch (error) {
    ElMessage.error(error?.message || '图片上传失败，请重试')
  } finally {
    uploading.value = false
  }
}

// 结束会话
async function handleEndSession() {
  const session = chatStore.activeSession
  if (!session || String(session.status || '').toUpperCase() === 'CLOSED') return
  try {
    await ElMessageBox.confirm('确定要结束当前会话吗？', '提示', { type: 'warning' })
    await endSession(session.id)
    chatStore.updateSessionStatus(session.id, 'CLOSED')
    chatStore.setActiveSession(null)
    ElMessage.success('会话已结束')
  } catch (e) {
    // 用户取消或结束会话失败
  }
}

async function handleTransfer() {
  if (activeSessionClosed.value || !chatStore.activeSessionId) return

  selectedStaffId.value = null
  transferNote.value = ''
  showTransferDialog.value = true

  try {
    const res = await getOnlineStaff()
    const currentStaffId = userStore.userInfo?.userId ?? userStore.userInfo?.id
availableStaff.value = (res.data || []).filter(s => s.id !== currentStaffId)
  } catch (e) {
    availableStaff.value = []
    ElMessage.error('获取可转接客服失败')
  }
}

// 确认转接
async function confirmTransfer() {
  if (!selectedStaffId.value) {
    ElMessage.warning('请选择要转接的客服')
    return
  }

  const target = availableStaff.value.find(s => s.id === selectedStaffId.value)
  try {
    // 交接说明以「内部备注」写入会话，客户不可见，接手客服可在消息流中看到
    if (transferNote.value.trim()) {
      try {
        await sendInternalNote(chatStore.activeSessionId, `【转接说明】${transferNote.value.trim()}`, staffProfile.value?.id)
      } catch (e) {
        // 备注失败不阻断转接
      }
    }
    await transferSession(chatStore.activeSessionId, target.id, target.name || target.realName || '')
    ElMessage.success(`已转接给 ${target.name || target.realName}`)
    showTransferDialog.value = false
    transferNote.value = ''
chatStore.removeSession(chatStore.activeSessionId)
  } catch (e) {
    ElMessage.error('转接失败，请重试')
  }
}

// 创建工单
async function handleCreateOrder() {
  try {
    const session = chatStore.activeSession
    const lastMsg = chatStore.currentMessages[chatStore.currentMessages.length - 1]
    await ElMessageBox.prompt('请输入工单标题', '创建工单', {
      confirmButtonText: '创建',
      cancelButtonText: '取消',
      inputPlaceholder: '工单标题'
    }).then(async ({ value }) => {
      await createWorkOrder({
        title: value,
        customerId: session?.customerId,
        customerName: session?.customerName,
        relatedChatId: chatStore.activeSessionId,
        description: lastMsg?.content || ''
      })
      ElMessage.success('工单已创建')
    })
  } catch (e) {
    // 用户取消
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (messageListRef.value) {
      messageListRef.value.scrollTop = messageListRef.value.scrollHeight
    }
  })
}

// ── 已读回执 ────────────────────────────────────────────────────────────────

/**
 * 是否展示「已读/未读」标记。
 * 只对「客服自己发出、且已落库（有服务端 id）」的普通消息展示：
 * 内部备注客户看不到、撤回消息无需回执、AI 消息与客户消息都不是「我发的」，一律不展示。
 */
function showReadReceipt(message) {
  if (!message || !message.id) return false
  if (messageSender(message) !== 'staff') return false
  if (message.recalled) return false
  if (String(message.contentType || '').toLowerCase() === 'internal') return false
  return true
}

function isMessageRead(message) {
  return Number(message && message.readStatus) === 1
}

function readReceiptText(message) {
  if (!showReadReceipt(message)) return ''
  return isMessageRead(message) ? '已读' : '未读'
}

let markReadTimer = null

/**
 * 上报已读（节流 500ms）。
 * 客户连续发多条消息时只打一次 HTTP；后端本身幂等，这里主要是省掉无谓请求。
 */
function scheduleMarkRead(sessionId) {
  if (!sessionId) return
  if (markReadTimer) clearTimeout(markReadTimer)
  markReadTimer = setTimeout(() => {
    markReadTimer = null
    markSessionReadNow(sessionId)
  }, 500)
}

/**
 * 立即上报已读。
 * 页面不可见（切走标签页 / 最小化）时不标记：「开着页面但没在看」不等于已读，
 * 否则客户会看到「已读」却迟迟等不到回复，比不显示更糟。重新可见时由
 * visibilitychange 兜底补标记。
 */
function markSessionReadNow(sessionId) {
  if (!sessionId || document.hidden) return
  markSessionRead(sessionId)
    .then(() => {
      // 以服务端结果为准把本地角标清零，避免本地计数与后端出现偏差
      chatStore.setSessionUnread(sessionId, 0)
    })
    .catch(() => {
      // 标记失败不影响聊天；下次打开会话 / 列表轮询会自行纠正，静默处理避免打扰客服
    })
}

function handleVisibilityChange() {
  if (document.hidden) return
  // 回到页面做两件事：① 补标已读；② 补拉历史消息。
  // 后台标签页期间浏览器会节流/挂起 WebSocket，那段时间的推送（含对方的已读回执）会整体丢失，
  // 只补标已读而不补消息，界面会永久缺消息（正是「消息没同步」的成因）。
  if (chatStore.activeSessionId) {
    markSessionReadNow(chatStore.activeSessionId)
    resyncActiveSessionMessages()
  }
}

function currentStaffId() {
  // 统一使用客服档案 ID（staff.id），避免与用户表 ID 混用导致列表查询/消息归属错乱。
  return staffProfile.value?.id ?? userStore.userInfo?.userId ?? userStore.userInfo?.id
}

function canRecallMessage(message) {
  const staffId = currentStaffId()
  return messageSender(message) === 'staff'
    && !message.recalled
    && message.id
    && staffId != null
    && String(message.senderId) === String(staffId)
}

async function recallStaffMessage(message) {
  try {
    await ElMessageBox.confirm('撤回后双方将看到“消息已撤回”，确定继续吗？', '撤回消息', {
      type: 'warning',
      confirmButtonText: '撤回',
      cancelButtonText: '取消'
    })
    const result = await recallMessage(message.id)
    chatStore.updateMessage(chatStore.activeSessionId, message.id, {
      ...(result.data || {}),
      content: '消息已撤回',
      recalled: true
    })
    ElMessage.success('消息已撤回')
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e.message || '撤回消息失败')
  }
}

function sourceLabel(source) {
  // 方案 X：只给用户看真正关心的两种回答来源；系统固定回复（META/NONE/I5）隐藏标签。
  // LLM/HYBRID 走 I3 混合检索主通道（TF-IDF 召回 + LLM Rerank + LLM 生成），仍由大模型作答。
  if (source === 'LLM' || source === 'HYBRID') return '大模型回答'
  if (source === 'TFIDF') return '知识库降级回答'
  if (source === 'META' || source === 'NONE' || source === 'I5') return '' // 系统固定回复：不显示标签
  return '兜底回答' // 其它未知来源 → 兜底（极少出现）
}

watch(() => chatStore.currentMessages.length, () => {
  scrollToBottom()
})

watch(activeSessionClosed, closed => {
  if (closed) {
    inputMessage.value = ''
    showQuickReplies.value = false
  }
})

// 初始化WebSocket连接
// ── I8 情绪风险告警（WebSocket EMOTION_ALERT）──
// emotionRiskMap: sessionId -> 风险元数据，用于会话列表红标 + 去重
const emotionRiskMap = reactive(new Map())
// 前端防抖：同一会话 30s 内不重复弹通知（后端已有 60s 防抖，此处再兜底一次）
const emotionAlertLastShown = new Map()
function handleEmotionAlert(data) {
  const sid = data.sessionId
  if (!sid) return
  emotionRiskMap.set(sid, {
    label: data.label,
    score: data.score,
    message: data.message,
    negativeCount: data.negativeCount || 2,
    timestamp: data.timestamp || Date.now()
  })
  const now = Date.now()
  const last = emotionAlertLastShown.get(sid) || 0
  if (now - last < 30000) return
  emotionAlertLastShown.set(sid, now)
  const session = chatStore.sessions.find(s => s.id === sid)
  const raw = data.message || ''
  const snippet = raw.length > 60 ? raw.slice(0, 60) + '…' : raw
  ElNotification({
    title: '⚠️ 客户情绪预警',
    type: 'warning',
    duration: 8000,
    message: h('div', [
      h('div', { style: 'margin-bottom:4px' }, `连续 ${data.negativeCount || 2} 条消极消息，情绪风险偏高`),
      h('div', { style: 'color:#666;font-size:12px' }, `「${snippet}」`),
      session
        ? h('div', { style: 'margin-top:6px;color:#2563eb;cursor:pointer' }, '点击查看会话 →')
        : h('div', { style: 'margin-top:6px;color:#999;font-size:12px' }, `会话 #${shortSessionId(sid)}`)
    ]),
    onClick: () => { if (session) selectSession(session) }
  })
}

function initWebSocket() {
  wsClient = createChatWebSocket({
    onMessage: (data) => {
      switch (String(data.type || data.eventType || '').toLowerCase()) {
        case 'joined':
          // 会话订阅确认，无需处理
          break
        case 'chat': {
          // 后端保存后回推的消息（含自己发出的和对方发来的）
          // 必须一并映射 contentType / internal：messageRowClass 靠 contentType==='internal'
          // 判定「内部备注」的左右位置与配色，漏掉会把备注渲染成一条普通的客服消息。
          // fromSelf：自己发出的消息不计入未读，否则客服自己发言会让别的会话冒出假红点。
          const fromSelf = String(data.senderType || '').toLowerCase() === 'staff'
          chatStore.addMessage(data.sessionId, {
            id: data.id,
            content: data.content,
            sender: data.senderType,
            senderType: data.senderType,
            senderId: data.senderId,
            contentType: data.contentType,
            mediaUrl: data.mediaUrl,
            readStatus: data.readStatus,
            internal: data.internal === true
              || String(data.contentType || '').toLowerCase() === 'internal',
            source: data.source,
            timestamp: data.createTime ? new Date(data.createTime).getTime() : (data.timestamp || Date.now())
          }, { fromSelf })
          // 只有「正在看这个会话 + 消息来自客户」才上报已读；
          // 不在当前会话、或页面不可见时保留未读，等客服真正查看时再标记。
          if (!fromSelf && data.sessionId === chatStore.activeSessionId) {
            scheduleMarkRead(data.sessionId)
          }
          break
        }
        case 'message_recalled':
          chatStore.updateMessage(data.sessionId, data.id, {
            content: data.content || '消息已撤回',
            recalled: true,
            recalledAt: data.recalledAt
          })
          break
        case 'message_read': {
          // 对方读了我发的消息。只有 readerRole 属于「对方」(customer) 时才刷新回执：
          // 我自己触发的那次标记也会被广播回本连接，若不加判断，
          // 刚发出的消息会被立刻显示成「已读」，形成假回执。
          if (String(data.readerRole || '').toLowerCase() === 'customer') {
            chatStore.markMessagesReadBySender(data.sessionId, ['staff'])
          }
          break
        }
        case 'new_session': {
          const sess = data.session || {}
          const isWaiting = String(sess.status || '').toUpperCase() === 'WAITING'
          const isMine = staffProfile.value?.id && String(sess.staffId) === String(staffProfile.value.id)
          // 只把「排队中」或「分配给自己」的会话加入列表；分配给其他客服的会话不显示在当前客服工作台
          if (isWaiting || isMine) {
            chatStore.addSession(sess)
            newSessionCount.value++
            // 只有在线客服才自动接待/弹提示；忙碌/离线时不打扰，避免误以为接到客户
            if (canAcceptCustomer.value && isMine) {
              if (waitingForNewSession.value) {
                waitingForNewSession.value = false
                selectSession(sess)
              }
              ElMessage.info(`新客户 ${sess.customerName} 接入`)
            }
          }
          break
        }
        case 'session_updated':
          // 会话状态变更：主动/转人工/分配/关闭，立即同步状态
          if (data.action === 'closed') {
            // 客户结束会话：直接从列表移除（不入工作台历史），避免和"排队"混淆
            chatStore.removeSession(data.sessionId)
          } else {
            refreshSessions()
          }
          break
        case 'session_end':
          chatStore.updateSessionStatus(data.sessionId, 'CLOSED')
          break
        case 'ai_transfer_confirm': {
          // 只有被选中的客服才弹确认框；忙碌/离开/离线的客服不该收到（后端已只选空闲客服，此处双保险）
          const targetId = String(data.targetStaffId || '')
          const myId = String(staffProfile.value?.id || '')
          if (targetId && myId && targetId !== myId) break
          if (!canAcceptCustomer.value) break
          aiTransferConfirm.visible = true
          aiTransferConfirm.session = data.session || null
          aiTransferConfirm.targetStaffId = data.targetStaffId
          break
        }
        case 'emotion_alert':
          // I8 客户情绪预警：连续消极达阈值后 AI 侧经 WS 广播给在线客服
          handleEmotionAlert(data)
          break
        case 'transfer':
          if (data.session) {
            chatStore.addSession(data.session)
            ElMessage.info(`收到转接会话：${data.session.customerName}`)
          } else {
            ElMessage.info(data.message || '客户已请求转人工')
            refreshSessions()
          }
          break
      }
    },
    onOpen: () => {
      chatStore.setWsConnected(true)
      ElMessage.success('实时连接已建立')
if (chatStore.activeSessionId) {
        wsClient.send({ type: 'JOIN', sessionId: chatStore.activeSessionId, timestamp: Date.now() })
      }
      // 重连成功后补拉历史：断线期间的消息与已读回执不会自动重放，只能靠历史接口补齐。
      // 首次连接时若尚未选中会话，本方法内部会自行跳过。
      resyncActiveSessionMessages()
    },
    onClose: () => {
      chatStore.setWsConnected(false)
    },
    onError: () => {
      ElMessage.error('WebSocket连接失败')
    }
  })

  wsClient.connect()
}

// 转人工接口会先把会话置为 WAITING；工作台加载：自己的 active/closed + 全量 waiting。
// 这样客服不会看到其他客服的接待中/已结束会话，避免忙碌/离线时误以为系统还在给自己派客。
async function refreshSessions() {
  try {
    const staffId = staffProfile.value?.id
    // 客服档案尚未加载时（如刚进入页面），只拉取排队列表，避免用用户ID错配导致列表为空。
    // 排队列表必须按 type=human 过滤：纯 AI 对话会话同样 status=waiting，但不属于排队客户。
    if (!staffId) {
      const waiting = await getWaitingQueue()
      chatStore.setSessions([...(waiting.data?.records || [])])
      return
    }
    // 只看「接待中」和「排队中」两类。已结束会话不进工作台，避免和排队混淆
    // （已结束会话如需查看，请到顶部"历史对话"页面）。
    const [active, waiting] = await Promise.all([
      getSessionList({ status: 'ACTIVE', type: 'human', page: 1, pageSize: 100, staffId }),
      getWaitingQueue()
    ])
    const merged = [
      ...(active.data?.records || []),
      ...(waiting.data?.records || [])
    ]
    const unique = Array.from(new Map(merged.map(session => [session.id, session])).values())
    chatStore.setSessions(unique)
  } catch (e) {
    ElMessage.error('获取待接待会话失败')
  }
}

// 加载快捷回复
async function loadQuickReplies() {
  try {
    const res = await getQuickReplies()
    if (res.data) {
      quickReplies.value = res.data
    }
  } catch (e) {
    quickReplies.value = []
    ElMessage.error('获取快捷回复失败')
  }
}

// 【重要】客服的在线状态一律以「用户手动设置」为准，且必须能跨刷新保持。
// 因此本组件（工作台）不自动置 online，也不自动置 offline：
//   - 置 online 会覆盖用户手动设的「离线/忙碌」，导致非在线客服仍被会话自动分配（已踩过坑）；
//   - 置 offline 会让「刷新页面」这种再正常不过的操作把状态改回离线，
//     因为 F5 刷新同样会触发 beforeunload / onUnmounted，无法与「关闭浏览器」区分。
// 状态的唯一入口是右上角下拉菜单（MainLayout.vue），状态本身持久化在 staff.online_status，
// 刷新后由 MainLayout / 本组件重新拉取即可还原。

onMounted(async () => {
  // 先加载客服本人档案，后续 refreshSessions/接入/发消息统一使用 staff.id，避免与用户表 ID 混用。
  if (userStore.isStaff && userStore.userInfo?.id) {
    try {
      const staff = await getStaffByUserId(userStore.userInfo.id)
      staffProfile.value = staff.data
    } catch (e) {
      // 档案缺失时不阻断工作台使用，降级仍用用户 ID
    }
  }
  // 这里刻意不注册 beforeunload：刷新页面同样会触发它，无法与「关闭浏览器」区分，
  // 一旦在里面置 offline，客服每次 F5 都会被踢下线，与「状态跨刷新保持」的要求冲突。

  // 档案加载后再拉会话列表，确保 active/closed 用 staff.id 查询
  await refreshSessions()

  loadQuickReplies()
  initWebSocket()
  sessionRefreshTimer = window.setInterval(refreshSessions, 500)

  // 预填已存在的 AI 转人工会话，避免初始加载时重复弹提示；
  // 之后才启用 watch，只提示新分配进来的 AI 转人工会话。
  for (const s of chatStore.sessions) {
    if (String(s.transferSource || '').toLowerCase() === 'ai') seenAiTransferIds.add(s.id)
  }
  watchEnabled = true

  // 标签页切回来时补标已读（离开期间到达的消息不该被「开着页面」误判为已读）
  document.addEventListener('visibilitychange', handleVisibilityChange)
})

onUnmounted(() => {
  if (wsClient) {
    wsClient.close()
  }
  if (sessionRefreshTimer) {
    window.clearInterval(sessionRefreshTimer)
    sessionRefreshTimer = null
  }
  if (markReadTimer) {
    clearTimeout(markReadTimer)
    markReadTimer = null
  }
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  // 不在此处置 offline：路由切换 / 刷新都会走 onUnmounted，会把用户手动设的状态冲掉。
  // 状态由用户通过右上角下拉显式控制，并持久化在 staff.online_status。
})
</script>

<style scoped>
/* 工作台三栏布局：会话列表 | 消息区 | 客户信息
   整体作为一块深色面板嵌在内容区中，靠描边与页面背景分离 */
.chat-workbench {
  display: flex;
  height: 100%;
  position: relative;
  isolation: isolate;
  background:
    radial-gradient(520px 360px at 52% 12%, rgba(48, 139, 255, .15), transparent 70%),
    var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  overflow: hidden;
}

.chat-workbench::before {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  z-index: 0;
  opacity: .42;
  background-image:
    linear-gradient(rgba(66, 117, 181, .06) 1px, transparent 1px),
    linear-gradient(90deg, rgba(66, 117, 181, .06) 1px, transparent 1px);
  background-size: 42px 42px;
}

.chat-workbench > * { position: relative; z-index: 1; }

/* 左侧会话面板：宽度由 inline style 动态控制（可拖拽），这里只给约束与底色 */
.session-panel {
  min-width: 200px;
  max-width: 480px;
  border-right: 1px solid var(--app-border);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  background: linear-gradient(180deg, rgba(246, 250, 255, .92), rgba(237, 245, 255, .84));
  overflow: hidden;
}

/* 收起会话列表：面板缩成窄条，展开按钮始终可见 */
.session-panel.collapsed {
  width: 44px;
  min-width: 44px;
  max-width: 44px;
}

/* 可拖拽分隔条：会话列表↔消息区、消息区↔客户信息。hover/拖拽时高亮主色 */
.panel-resizer {
  width: 5px;
  flex-shrink: 0;
  cursor: col-resize;
  background: transparent;
  position: relative;
  transition: background-color 0.15s ease;
  z-index: 5;
}
.panel-resizer::after {
  content: '';
  position: absolute;
  left: 2px;
  top: 0;
  bottom: 0;
  width: 1px;
  background: var(--app-border);
}
.panel-resizer:hover,
.panel-resizer.active {
  background: var(--app-primary);
}
.panel-resizer:hover::after,
.panel-resizer.active::after {
  background: transparent;
}

.panel-header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.session-panel-collapsed {
  display: flex;
  justify-content: center;
  padding-top: 16px;
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px;
  border-bottom: 1px solid var(--app-border);
}

.panel-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--app-text);
}

.session-search {
  padding: 12px 16px;
}

.session-list {
  flex: 1;
  overflow-y: auto;
}

.session-item {
  display: flex;
  align-items: center;
  padding: 12px 14px;
  margin: 2px 8px;
  border-radius: 8px;
  cursor: pointer;
  transition: background-color 0.2s ease;
  position: relative;
}

.session-item:hover {
  background-color: var(--app-surface-3);
}

/* 当前会话：主色底 + 左侧指示条，多会话并行时不会看错 */
.session-item.active {
  background-color: var(--app-primary-soft);
}

.session-item.active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 3px;
  height: 20px;
  border-radius: 2px;
  background: var(--app-primary);
}

.session-avatar {
  background: var(--app-primary);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  flex-shrink: 0;
}

.session-avatar-badge {
  flex-shrink: 0;
}

.session-avatar-badge :deep(.el-badge__content) {
  top: 0;
  right: 0;
  transform: translate(45%, -35%);
  z-index: 1;
}

.session-info {
  flex: 1;
  margin-left: 10px;
  overflow: hidden;
}

.session-name-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.session-title {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: 4px;
  white-space: nowrap;
  overflow: hidden;
}

.session-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--app-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-short-id {
  color: var(--app-text-mute);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  flex-shrink: 0;
}

.session-title :deep(.el-tag) {
  flex-shrink: 0;
}

.session-time {
  font-size: 12px;
  color: var(--app-text-mute);
  flex-shrink: 0;
}

.session-last-msg {
  font-size: 12px;
  color: var(--app-text-mute);
  margin-top: 4px;
}

.session-queue-info {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 6px;
}

.session-queue-text {
  font-size: 12px;
  color: var(--app-warning, #e6a23c);
}

/* 中间消息面板 */
.message-panel {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  position: relative;
  background: var(--app-surface);
  isolation: isolate;
}

.message-panel::before {
  content: '';
  position: absolute;
  width: 460px;
  height: 300px;
  right: -160px;
  top: 58px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(37, 99, 235, .18), transparent 70%);
  filter: blur(14px);
  pointer-events: none;
  z-index: -1;
  animation: message-glow 16s ease-in-out infinite alternate;
}

@keyframes message-glow {
  from { transform: translate3d(-18px, 12px, 0); opacity: .5; }
  to { transform: translate3d(14px, -8px, 0); opacity: .95; }
}

.msg-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  border-bottom: 1px solid var(--app-border);
  background: linear-gradient(90deg, rgba(245, 250, 255, .96), rgba(221, 239, 255, .78));
  box-shadow: inset 0 -1px 0 rgba(74, 143, 221, .10);
}

.msg-header-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.msg-header-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--app-text);
}

.msg-header-actions {
  display: flex;
  gap: 8px;
}

/* 消息列表 */
/* 消息列表：可滚动区域，比面板底色略深，形成"对话画布"的层次 */
.message-list {
  flex: 1;
  overflow-y: auto;
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 16px;
  background:
    radial-gradient(520px 260px at 78% 8%, rgba(37, 99, 235, .10), transparent 72%),
    radial-gradient(420px 280px at 18% 88%, rgba(8, 145, 178, .07), transparent 72%),
    var(--app-bg);
}

.message-row {
  display: flex;
}

.message-row--left {
  justify-content: flex-start;
}

.message-row--staff {
  justify-content: flex-end;
}

/* 内部备注：仅客服可见，用醒目底色区别于普通消息 */
.message-row--internal {
  justify-content: flex-start;
}

.message-row--internal .message-bubble {
  background: #fdf6ec;
  border: 1px dashed #e6a23c;
  color: #b88230;
}

/* 内部备注的气泡同时带有 .staff 类，而 .message-bubble.staff 与上面的选择器
   特异性相同且定义位置更靠后，会把米黄底改回蓝色实底、失去"备注"的视觉区分。
   这里用组合选择器提高特异性，确保内部备注始终是米黄虚线样式。 */
.message-row--internal .message-bubble.staff,
.message-row--internal .message-bubble.customer,
.message-row--internal .message-bubble.ai {
  background: #fdf6ec;
  border: 1px dashed #e6a23c;
  color: #b88230;
}

.internal-hint {
  font-size: 12px;
  color: var(--app-text-mute);
  margin-left: 4px;
}

.message-bubble {
  max-width: 65%;
  padding: 10px 14px;
  border-radius: 12px;
  word-break: break-word;
  line-height: 1.5;
}

/* 三种角色气泡：客户白底描边 / 客服主色实底 / AI 淡青底
   与 global.css 的 .message-bubble 规则保持一致，此处为工作台内的局部微调。
   注意：scoped 样式优先级高于 global.css，两处必须同步修改，
   否则这里的旧值会把全局的新配色盖回去 */
.message-bubble.customer {
  background: var(--app-surface);
  color: var(--app-text);
  border: 1px solid var(--app-border);
  border-top-left-radius: 2px;
  box-shadow: var(--app-shadow-xs);
}

.message-bubble.staff {
  background: var(--app-primary);
  color: #fff;
  border: 1px solid var(--app-primary);
  border-top-right-radius: 2px;
  box-shadow: 0 1px 3px rgba(37, 99, 235, 0.24);
}

.message-bubble.ai {
  background: var(--app-info-soft);
  color: var(--app-text);
  border: 1px solid rgba(8, 145, 178, 0.24);
  border-top-left-radius: 2px;
}

.message-row--staff .message-time {
  text-align: right;
}

.message-row--left .message-time {
  text-align: left;
}

/* 消息底部信息行：时间 + 已读回执 */
.message-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 2px;
}

.message-row--staff .message-meta {
  justify-content: flex-end;
}

.message-row--left .message-meta {
  justify-content: flex-start;
}

/* 已读回执：未读弱化为辅助文字，已读用主色，避免抢消息正文的视觉重心 */
.read-receipt {
  font-size: 12px;
  color: var(--app-text-mute);
  user-select: none;
}

.read-receipt.is-read {
  color: var(--app-primary);
}

.message-sender {
  font-size: 12px;
  opacity: 0.7;
  margin-bottom: 4px;
}

.message-content {
  font-size: 14px;
}

/* 图片消息：限宽高，圆角，点击由 el-image 自带预览放大 */
.message-image {
  display: block;
  max-width: 240px;
  max-height: 240px;
  border-radius: 8px;
  cursor: zoom-in;
  background: var(--app-surface);
}

.message-content.recalled {
  color: var(--app-text-mute);
  font-style: italic;
}

.message-actions {
  margin-top: 2px;
  text-align: right;
}

.message-time {
  font-size: 11px;
  opacity: 0.5;
  margin-top: 6px;
  text-align: right;
}

.ai-history-section {
  margin-bottom: 16px;
  border-radius: 8px;
  padding: 8px 12px;
}

/* AI 转接摘要卡：始终可见，放在消息区顶部，客服一眼看到上下文 */
.transfer-summary-card {
  margin-bottom: 12px;
  border: 1px solid var(--app-primary);
  border-left: 3px solid var(--app-primary);
  border-radius: 8px;
  padding: 10px 14px;
  background: var(--app-bg-soft);
}
.transfer-summary-card .ts-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
  color: var(--app-primary);
  font-size: 13px;
  font-weight: 600;
}
.transfer-summary-card .ts-icon {
  font-size: 15px;
}
.transfer-summary-card .ts-body {
  font-size: 13px;
  line-height: 1.6;
  color: var(--app-text);
  white-space: pre-wrap;
}

/* 打开 AI 转人工会话时，给横幅加 3 次柔和脉冲，让客服明确知道有上下文要看。
   比起列表项呼吸更有信息价值（直接告诉客服看哪儿）。 */
.ai-history-section.flash {
  animation: ai-history-flash 1s ease-in-out 3;
  background-color: var(--app-bg-soft);
}

@keyframes ai-history-flash {
  0%, 100% { box-shadow: 0 0 0 0 rgba(37, 99, 235, 0); }
  50% { box-shadow: 0 0 0 4px rgba(37, 99, 235, 0.28); background-color: rgba(37, 99, 235, 0.06); }
}

.ai-history-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.ai-history-title {
  font-size: 12px;
  color: var(--app-text-mute);
}

/* AI 转人工会话在列表里的低调标识：左侧主色细线 + 角标，不抢视线 */
.session-item.ai-transfer {
  border-left: 3px solid var(--app-primary);
}

.ai-transfer-tag {
  margin-left: 6px;
}

/* 新分配的 AI 转人工会话呼吸高亮，4 秒后由脚本移除 class 停止 */
.session-item.session-highlight {
  animation: ai-transfer-pulse 1.1s ease-in-out 3;
}

@keyframes ai-transfer-pulse {
  0%, 100% { box-shadow: 0 0 0 0 rgba(37, 99, 235, 0); }
  50% { box-shadow: 0 0 0 4px rgba(37, 99, 235, 0.32); }
}

.ai-history-divider {
  text-align: center;
  margin-bottom: 12px;
  position: relative;
}

.ai-history-divider::before {
  content: '';
  position: absolute;
  top: 50%;
  left: 0;
  right: 0;
  height: 1px;
  background: var(--app-border);
}

/* 分隔文字需盖住下方横线，背景色必须与消息列表底色一致 */
.ai-history-divider span {
  background: var(--app-bg);
  padding: 0 12px;
  font-size: 12px;
  color: var(--app-text-mute);
  position: relative;
}

.empty-messages {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

.closed-session-notice {
  align-self: center;
  margin: 0 0 8px;
  padding: 6px 14px;
  color: var(--app-text-mute);
  font-size: 12px;
  background: var(--app-surface-2);
  border: 1px solid var(--app-border);
  border-radius: 6px;
}

.no-session {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--app-bg);
}

.waiting-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.waiting-icon {
  color: var(--app-primary);
}

.waiting-text {
  font-size: 16px;
  font-weight: 500;
  color: var(--app-text);
  margin: 0;
}

.waiting-hint {
  font-size: 13px;
  color: var(--app-text-mute);
  margin: 0;
}

/* 快捷回复（话术库） */
.quick-reply-bar {
  padding: 10px 20px;
  border-top: 1px solid var(--app-border);
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: var(--app-bg-soft);
}

.quick-reply-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.quick-reply-list {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  max-height: 96px;
  overflow-y: auto;
}

.quick-reply-label {
  font-size: 12px;
  color: var(--app-text-mute);
  flex-shrink: 0;
}

.quick-reply-hint {
  font-size: 12px;
  color: var(--app-text-mute);
}

.recent-orders-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.recent-order-card {
  background: var(--app-surface-2);
  border: 1px solid var(--app-border);
  border-radius: 8px;
}

.recent-order-card :deep(.el-card__header) {
  padding: 10px 12px;
}

.recent-order-card :deep(.el-card__body) {
  padding: 0 12px 8px;
}

.order-title-row,
.order-card-meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.order-title-row {
  justify-content: space-between;
}

.order-title-row .el-link {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.order-card-meta {
  margin-top: 6px;
  color: var(--app-text-mute);
  font-size: 11px;
  flex-wrap: wrap;
}

/* 当前会话工单高亮 */
.recent-order-card.is-current-session {
  border-color: var(--el-color-success);
  box-shadow: 0 0 0 1px var(--el-color-success-light-5);
}

.order-card-actions {
  display: flex;
  justify-content: flex-end;
  gap: 4px;
  margin-top: 4px;
}

.order-detail-loading {
  min-height: 200px;
}

.order-detail-footer {
  margin-top: 16px;
  text-align: right;
}

/* 输入区域 */
/* 输入区：与顶部信息栏同色，把消息画布"夹"在中间 */
.input-area {
  border-top: 1px solid var(--app-border);
  padding: 12px 20px;
  background: linear-gradient(90deg, rgba(246, 250, 255, .96), rgba(232, 243, 255, .84));
}

.input-toolbar {
  margin-bottom: 8px;
}

.input-main {
  margin-bottom: 8px;
}

.input-main :deep(.el-textarea__inner) {
  border-radius: 8px;
  padding: 10px 12px;
  font-size: 14px;
}

.input-actions {
  display: flex;
  justify-content: flex-end;
}

/* 右侧客户信息面板 */
/* 右侧客户信息面板：与左侧会话列表同色，形成左右对称的框架感 */
.customer-panel {
  min-width: 200px;
  max-width: 480px;
  border-left: 1px solid var(--app-border);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  background: linear-gradient(180deg, rgba(246, 250, 255, .88), rgba(237, 245, 255, .78));
  overflow-y: auto;
}

/* 收起：与左侧会话面板收起后对称，缩成 44px 窄条，仅留展开按钮 */
.customer-panel.collapsed {
  width: 44px;
  min-width: 44px;
  max-width: 44px;
  overflow: hidden;
}

.customer-panel-collapsed {
  display: flex;
  justify-content: center;
  padding-top: 16px;
}

.customer-detail {
  padding: 20px;
  text-align: center;
}

.customer-avatar {
  background: var(--app-primary);
  color: #fff;
  font-size: 24px;
  font-weight: 600;
  margin-bottom: 12px;
  box-shadow: 0 2px 8px rgba(37, 99, 235, 0.22);
}

.customer-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--app-text);
  margin-bottom: 16px;
}

.customer-desc {
  text-align: left;
}

.customer-tags {
  margin-top: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.sub-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--app-text);
  margin-bottom: 12px;
  text-align: left;
}

.order-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 0;
  border-bottom: 1px solid var(--app-border);
}

.order-item:last-child {
  border-bottom: none;
}
</style>











