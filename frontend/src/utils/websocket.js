/**
 * WebSocket 封装类
 * 支持自动重连、心跳检测、消息收发
 */
export class WebSocketClient {
  constructor(options = {}) {
    this.url = options.url || ''
    this.token = options.token || ''
    this.onMessage = options.onMessage || (() => {})
    this.onOpen = options.onOpen || (() => {})
    this.onClose = options.onClose || (() => {})
    this.onError = options.onError || (() => {})

    this.ws = null
    this.reconnectTimer = null
    this.heartbeatTimer = null
    this.reconnectCount = 0
    this.maxReconnectCount = options.maxReconnectCount || 10
    this.reconnectInterval = options.reconnectInterval || 3000
    this.maxReconnectDelay = options.maxReconnectDelay || 10000
    this.heartbeatInterval = options.heartbeatInterval || 30000
    // 最近一次收到 PONG 的时间，用于识别"服务端已不响应但 TCP 未断"的半开连接（建议-13）
    this.lastPongTime = 0
    // 判活超时：超过该时长未收到 PONG 即认为连接已失效（默认 2 个心跳周期 + 5s 容差）
    this.heartbeatTimeout = options.heartbeatTimeout || this.heartbeatInterval * 2 + 5000
    this.isManualClose = false
    this.isConnecting = false
    this.onReconnecting = options.onReconnecting || (() => {})
    this.onReconnectGiveUp = options.onReconnectGiveUp || (() => {})
  }

  /**
   * 连接 WebSocket
   */
  connect() {
    if (this.isConnecting) return
    this.isConnecting = true
    this.isManualClose = false

    try {
      // 子协议鉴权（建议-11）：把 token 放进 WebSocket 子协议头 Sec-WebSocket-Protocol
      // （new WebSocket(url, ['jwt', token])），而非拼在 URL 后面，
      // 这样 token 不会出现在浏览器地址栏 / nginx 访问日志里。
      // 网关 JwtAuthGlobalFilter 优先读该子协议头，并回显 jwt 子协议完成握手。
      const fullUrl = this.url
      this.ws = this.token
        ? new WebSocket(fullUrl, ['jwt', this.token])
        : new WebSocket(fullUrl)

      this.ws.onopen = (event) => {
        this.isConnecting = false
        this.reconnectCount = 0
        this.lastPongTime = Date.now()
        console.log('[WebSocket] 连接成功')
        this.onOpen(event)
        this.startHeartbeat()
      }

      this.ws.onmessage = (event) => {
        try {
          const data = JSON.parse(event.data)

          // 处理心跳响应
          const messageType = String(data.type || data.eventType || '').toLowerCase()
          if (messageType === 'pong') {
            this.lastPongTime = Date.now()
            return
          }

          this.onMessage(data)
        } catch (e) {
          console.error('[WebSocket] 消息解析失败:', e)
        }
      }

      this.ws.onclose = (event) => {
        this.isConnecting = false
        this.stopHeartbeat()
        console.log('[WebSocket] 连接关闭', event.code, event.reason)

        if (!this.isManualClose) {
          this.onClose(event)
          this.reconnect()
        }
      }

      this.ws.onerror = (event) => {
        this.isConnecting = false
        console.error('[WebSocket] 连接错误:', event)
        this.onError(event)
        // 兜底重连：部分浏览器触发 onerror 后不一定再触发 onclose，仅挂 onclose 会导致连接永久失效；
        // reconnect() 内部有去重，与 onclose 同时触发也不会重复建连（建议-13）
        if (!this.isManualClose) {
          this.reconnect()
        }
      }
    } catch (error) {
      this.isConnecting = false
      console.error('[WebSocket] 创建连接失败:', error)
      this.reconnect()
    }
  }

  /**
   * 发送消息
   */
  send(data) {
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      const message = typeof data === 'string' ? data : JSON.stringify(data)
      this.ws.send(message)
      return true
    }
    console.warn('[WebSocket] 连接未就绪，无法发送消息')
    return false
  }

  /**
   * 订阅指定聊天会话，之后该会话的消息才会推送到此连接。
   * 打开/切换会话时调用。
   */
  joinSession(sessionId) {
    return this.send({ type: 'JOIN', sessionId, timestamp: Date.now() })
  }

  /**
   * 开始心跳检测（建议-13：不仅定时发 PING，还要按 PONG 是否按时到达判活）
   */
  startHeartbeat() {
    this.stopHeartbeat()
    this.lastPongTime = Date.now()
    this.heartbeatTimer = setInterval(() => {
      // 半开连接检测：TCP 未断但服务端已不响应，onclose 不会触发，只能靠心跳超时主动断开重连
      if (this.lastPongTime && Date.now() - this.lastPongTime > this.heartbeatTimeout) {
        console.warn('[WebSocket] 心跳超时（未收到 PONG），判定连接已失效，主动重连')
        this.stopHeartbeat()
        if (this.ws) {
          try {
            // close 会触发 onclose -> reconnect()
            this.ws.close()
          } catch (e) {
            // 关闭失败时兜底直接重连
            if (!this.isManualClose) this.reconnect()
          }
        }
        return
      }
      this.send({ type: 'PING', timestamp: Date.now() })
    }, this.heartbeatInterval)
  }

  /**
   * 停止心跳检测
   */
  stopHeartbeat() {
    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer)
      this.heartbeatTimer = null
    }
  }

  /**
   * 自动重连
   */
  reconnect() {
    if (this.isManualClose) return
    // 去重：onerror 与 onclose 可能先后触发，已有排队中的重连就不再重复安排
    if (this.reconnectTimer) return
    if (this.reconnectCount >= this.maxReconnectCount) {
      console.warn('[WebSocket] 已达到最大重连次数，停止重连')
      this.onReconnectGiveUp()
      return
    }

    this.reconnectCount++
    // 指数退避：基础间隔 * 2^(n-1)，封顶 maxReconnectDelay（默认 10s），避免抖动期疯狂重连
    const delay = Math.min(
      this.reconnectInterval * Math.pow(2, this.reconnectCount - 1),
      this.maxReconnectDelay
    )
    console.log(`[WebSocket] 第 ${this.reconnectCount} 次重连（${delay}ms 后）...`)
    this.onReconnecting(this.reconnectCount, delay)

    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null
      this.connect()
    }, delay)
  }

  /**
   * 手动关闭连接
   */
  close() {
    this.isManualClose = true
    this.stopHeartbeat()

    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer)
      this.reconnectTimer = null
    }

    if (this.ws) {
      this.ws.close()
      this.ws = null
    }
  }

  /**
   * 获取连接状态
   */
  getReadyState() {
    return this.ws ? this.ws.readyState : WebSocket.CLOSED
  }

  /**
   * 更新 Token
   */
  updateToken(newToken) {
    this.token = newToken
  }
}

/**
 * 创建客服 WebSocket 连接
 * @param {Object} options 配置项
 * @returns {WebSocketClient}
 */
export function createChatWebSocket(options = {}) {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  const host = window.location.host
  const baseUrl = options.baseUrl || `${protocol}//${host}`

  return new WebSocketClient({
    url: `${baseUrl}/ws/chat`,
    token: options.token || localStorage.getItem('token') || '',
    onMessage: options.onMessage || (() => {}),
    onOpen: options.onOpen || (() => {}),
    onClose: options.onClose || (() => {}),
    onError: options.onError || (() => {}),
    ...options
  })
}

export default WebSocketClient
