<!--
  统一登录入口（LoginView.vue）
  ----------------------------------------------------------------------------
  三个角色（管理员 / 客服人员 / 普通客户）共用本页面，登录成功后按后端返回的
  真实角色跳转到不同的工作端。

  设计说明：
    1. 左右分栏：左侧承载项目简介与技术亮点，右侧为登录卡片，答辩时评委
       一进入系统就能看到项目定位。
    2. 深色科技风格。卡片与能力卡的质感由「半透明底 + 1px 描边 + box-shadow」
       实现，磨砂走 theme.css 的 tex-b-glass-2（T2 内容卡档）：支持
       backdrop-filter 时半透明 + 模糊，不支持时回退为近不透明底，
       两种都是完整视觉，不存在"不支持就塌掉"。
       （历史注记：此处曾以"Docker 容器内 Chromium 合成层渲染异常、整块变黑/闪烁"
        为由声明全局规避 backdrop-filter，但实现其实一直在用。该结论已于
        2026-09-30 在本地 vite + 无头 Chromium 上实测推翻——登录卡正常渲染，
        无变黑、无塌陷、无闪烁，故按实测结论改为正常使用磨砂。
        演示形态也已在同一天从 Docker 切为本地进程。）
    3. 背景装饰全部是 CSS：径向渐变、线性网格、以及 0 DOM 节点的星场
       （.bg-starfield / tex-b-stars），另有 28 个 DOM 粒子（.particle-field）
       与一圈旋转流光边框（tex-b-ring）。动画只用 transform / opacity，
       无 canvas、无 3D、无滤镜，投屏演示不掉帧。
    4. 登录逻辑走真实后端接口（userStore.login → /auth/login），
       登录成功后由后端返回真实角色驱动跳转。
-->
<template>
  <div class="login-page tex-rich">
    <!-- 背景装饰层：纯 CSS 实现，不参与交互 -->
    <div class="bg-grid"></div>
    <div class="bg-starfield tex-b-stars" aria-hidden="true"></div>
    <div class="bg-glow bg-glow--primary"></div>
    <div class="bg-glow bg-glow--cyan"></div>
    <div class="bg-ribbon" aria-hidden="true"></div>
    <div class="hero-beacon" aria-hidden="true"><span class="beacon-core"></span><span class="beacon-ring beacon-ring--one"></span><span class="beacon-ring beacon-ring--two"></span></div>
    <div class="particle-field" aria-hidden="true">
      <i
        v-for="n in 28"
        :key="n"
        class="particle"
        :style="{ '--x': `${(n * 37) % 96}%`, '--y': `${(n * 61) % 92}%`, '--delay': `${-(n % 9)}s` }"
      ></i>
    </div>

    <div class="login-wrapper">
      <!-- ==================== 左侧：项目简介 ==================== -->
      <section class="intro-panel">
        <div class="brand">
          <span class="brand-logo">
            <el-icon :size="26"><Headset /></el-icon>
          </span>
          <div class="brand-text">
            <h1 class="brand-name">智能企业 AI 客服系统</h1>
            <p class="brand-en">Smart Enterprise AI Customer Service</p>
          </div>
        </div>

        <p class="intro-desc">
          基于 Spring Cloud 微服务架构与大语言模型构建的企业级客服平台。
          支持 AI 自动应答、智能转人工、工单全流程流转与服务质量分析，
          为企业提供 7×24 小时不间断的智能客户服务能力。
        </p>

        <!-- 核心能力：对应系统的四大功能模块 -->
        <ul class="feature-list">
          <!-- 能力卡同样走 T2：支持 backdrop-filter 时呈现磨砂，
               不支持时回退为近不透明白底，两种情况都是完整效果 -->
          <li v-for="item in features" :key="item.title" class="feature-item tex-b-glass-2">
            <span class="feature-icon">
              <el-icon :size="18"><component :is="item.icon" /></el-icon>
            </span>
            <div class="feature-body">
              <span class="feature-title">{{ item.title }}</span>
              <span class="feature-desc">{{ item.desc }}</span>
            </div>
          </li>
        </ul>

        <!-- 架构指标：静态展示项目规模，无需接口 -->
        <div class="intro-stats">
          <div v-for="s in stats" :key="s.label" class="stat-item">
            <span class="stat-num">{{ s.value }}</span>
            <span class="stat-text">{{ s.label }}</span>
          </div>
        </div>
      </section>
      <!-- ==================== 右侧：登录卡片 ==================== -->
      <section class="login-panel">
        <!-- 登录卡片：T2 内容卡档磨砂 + 一圈旋转流光（tex-b-ring）。
             用 T2 而非 T1，因为卡片压在深色壳上——半透明度太低会把底下深色透上来，
             把"请使用您的企业账号登录"这类次要文字压到读不清。 -->
        <div class="login-card tex-b-glass-2 tex-b-ring">
          <header class="card-head">
            <h2 class="card-title">登录系统</h2>
            <p class="card-sub">请使用您的企业账号登录</p>
          </header>

          <el-form
            ref="loginFormRef"
            :model="loginForm"
            :rules="loginRules"
            class="login-form"
            @keyup.enter="handleLogin"
          >
            <el-form-item prop="username">
              <el-input
                v-model="loginForm.username"
                placeholder="请输入用户名"
                size="large"
                :prefix-icon="User"
              />
            </el-form-item>

            <el-form-item prop="password">
              <el-input
                v-model="loginForm.password"
                type="password"
                placeholder="请输入密码"
                size="large"
                show-password
                :prefix-icon="Lock"
              />
            </el-form-item>

            <!-- 账号锁定提示：连续输错密码达到阈值时由后端返回 423 -->
            <el-alert
              v-if="lockedMsg"
              :title="lockedMsg"
              type="error"
              :closable="false"
              show-icon
              class="lock-alert"
            />

            <div class="form-extra">
              <el-checkbox v-model="loginForm.remember" @change="handleRememberChange">记住密码</el-checkbox>
              <el-link
                type="primary"
                :underline="false"
                class="forgot-link"
                @click="router.push('/forgot-password')"
              >
                忘记密码？
              </el-link>
            </div>

            <el-form-item>
              <el-button
                type="primary"
                size="large"
                :loading="loading"
                class="login-btn"
                @click="handleLogin"
              >
                {{ loading ? '登录中...' : '登 录' }}
              </el-button>
            </el-form-item>
          </el-form>

          <footer class="card-foot">
            <span class="demo-account">演示账号：admin / admin123</span>
            <el-link
              type="primary"
              :underline="false"
              @click="router.push('/register')"
            >
              注册客户账号
            </el-link>
          </footer>
        </div>
      </section>
    </div>

    <!-- 方案B：临时密码首次登录，强制修改密码（不可关闭，改完才能进入系统） -->
    <el-dialog
      v-model="forceChangeVisible"
      title="首次登录，请修改密码"
      width="420px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="false"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="当前使用的是管理员下发的临时密码"
        description="为保障账号安全，请先设置您自己的新密码。"
        style="margin-bottom: 16px"
      />
      <el-form ref="forceFormRef" :model="forceForm" :rules="forceRules" label-width="80px">
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="forceForm.newPassword" type="password" show-password placeholder="请输入新密码（6-20 位）" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="forceForm.confirmPassword" type="password" show-password placeholder="请再次输入新密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="handleForceLogout">退出登录</el-button>
        <el-button type="primary" :loading="forceLoading" @click="handleForceChange">确认修改</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import {
  User, Lock, Headset, MagicStick, Connection,
  Tickets, DataLine
} from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { changePassword } from '@/api/auth'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()
const loginFormRef = ref(null)
const loading = ref(false)
// 账号锁定提示文案（后端返回 423 时填充）
const lockedMsg = ref('')

// 方案B：管理员重置密码后的临时密码首次登录，强制修改密码
const forceChangeVisible = ref(false)
const forceLoading = ref(false)
const forceFormRef = ref(null)
const forceForm = reactive({ newPassword: '', confirmPassword: '' })
const forceRules = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度需为 6 到 20 个字符', trigger: 'blur' },
    {
      validator: (rule, value, cb) => {
        if (value === loginForm.password) cb(new Error('新密码不能与临时密码相同'))
        else cb()
      },
      trigger: 'blur'
    }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, cb) => {
        if (value !== forceForm.newPassword) cb(new Error('两次输入的密码不一致'))
        else cb()
      },
      trigger: 'blur'
    }
  ]
}

async function handleForceChange() {
  if (!forceFormRef.value) return
  await forceFormRef.value.validate(async (valid) => {
    if (!valid) return
    forceLoading.value = true
    try {
      // 旧密码即刚登录用的临时密码
      await changePassword(userStore.userInfo.userId, { oldPassword: loginForm.password, newPassword: forceForm.newPassword })
      // 密码已变更，旧的记住密码数据不再是有效凭据
      clearRememberedAccount()
      loginForm.password = ''
      ElMessage.success('密码修改成功，即将进入系统')
      forceChangeVisible.value = false
      if (userStore.isAdmin || userStore.isStaff) {
        router.push('/dashboard')
      } else {
        router.push('/customer/tickets')
      }
    } catch (e) {
      // 错误已由拦截器处理
    } finally {
      forceLoading.value = false
    }
  })
}

function handleForceLogout() {
  userStore.logout()
  forceChangeVisible.value = false
  loginForm.password = ''
  // 临时密码已作废，同步清掉可能残留的记住密码数据
  clearRememberedAccount()
  ElMessage.info('已退出登录')
}

/* ------------------------- 左侧静态展示内容 ------------------------- */

// 核心能力：与系统四大功能模块一一对应
const features = [
  { icon: MagicStick, title: 'AI 智能应答', desc: '大模型语义理解，知识库 TF-IDF 兜底' },
  { icon: Connection, title: '智能转人工', desc: '排队调度与会话上下文无缝交接' },
  { icon: Tickets, title: '工单全流程', desc: '创建、转派、处理到归档闭环管理' },
  { icon: DataLine, title: '服务数据分析', desc: '接待量、满意度与绩效多维统计' }
]

// 架构指标：静态数字，用于说明项目规模
const stats = [
  { value: '7', label: '微服务模块' },
  { value: '3', label: '角色权限' },
  { value: '24h', label: '不间断服务' }
]

/* --------------------------- 登录表单逻辑 --------------------------- */

const loginForm = reactive({
  username: '',
  password: '',
  remember: false
})

// 表单校验规则
const loginRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { max: 20, message: '用户名长度不能超过 20 个字符', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度在 6 到 20 个字符', trigger: 'blur' }
  ]
}

/* --------------------------- 记住密码 --------------------------- */

// 存储键沿用项目 scs_ 前缀约定（与 MainLayout 的 scs_sidebar_collapsed 一致）
const REMEMBER_KEY = 'scs_remember_account'

/**
 * 口令编码：仅做 Base64 混淆，避免凭据以明文形态直接躺在 localStorage 里。
 * 注意 Base64 是「编码」而非「加密」，本机脚本仍可还原，安全性靠物理设备边界。
 * 本功能定位是演示/内网环境的便捷登录；生产环境应改用 refresh token +
 * HttpOnly Cookie，不要把用户凭据放进 localStorage。
 */
function encodePassword(raw) {
  try {
    // 先做 URI 编码再 base64，规避 btoa 无法处理中文/emoji 的问题
    return btoa(encodeURIComponent(raw))
  } catch (e) {
    return ''
  }
}

function decodePassword(encoded) {
  try {
    return decodeURIComponent(atob(encoded))
  } catch (e) {
    return ''
  }
}

/** 读取本地记住的账号，数据损坏时静默清理并返回 null */
function readRememberedAccount() {
  try {
    const raw = localStorage.getItem(REMEMBER_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed || !parsed.username) return null
    return {
      username: String(parsed.username),
      password: decodePassword(parsed.password || '')
    }
  } catch (e) {
    localStorage.removeItem(REMEMBER_KEY)
    return null
  }
}

function saveRememberedAccount(username, password) {
  try {
    localStorage.setItem(REMEMBER_KEY, JSON.stringify({
      username,
      password: encodePassword(password),
      savedAt: Date.now()
    }))
  } catch (e) {
    // 隐私模式 / 存储配额已满：记住密码失效但不影响本次登录
  }
}

function clearRememberedAccount() {
  try {
    localStorage.removeItem(REMEMBER_KEY)
  } catch (e) {
    // 忽略清理失败
  }
}

// 取消勾选时立即清除本地凭据，避免"取消后仍被记住"的错觉
function handleRememberChange(checked) {
  if (!checked) clearRememberedAccount()
}

// 进入页面时回填上次记住的账号密码
onMounted(() => {
  const remembered = readRememberedAccount()
  if (!remembered) return
  loginForm.username = remembered.username
  loginForm.password = remembered.password
  loginForm.remember = true
})

/**
 * 登录处理：校验 → 调用真实登录接口 → 按后端角色跳转。
 * 真实权限一律由后端返回的 role 决定，登录页不再让用户选择身份。
 */
async function handleLogin() {
  if (!loginFormRef.value) return

  lockedMsg.value = ''

  // 表单校验未通过时直接中断
  try {
    await loginFormRef.value.validate()
  } catch {
    return
  }

  loading.value = true
  try {
    const loginData = await userStore.login(loginForm.username, loginForm.password)
    // 方案B：临时密码登录时后端返回 mustChangePassword，强制先改密再进入系统
    if (loginData?.mustChangePassword) {
      // 临时密码改完即失效，写入记住密码反而会害用户下次登录失败
      clearRememberedAccount()
      forceChangeVisible.value = true
      return
    }

    // 登录成功后再落盘：输错密码时不会覆盖掉原本正确的凭据
    if (loginForm.remember) {
      saveRememberedAccount(loginForm.username, loginForm.password)
    } else {
      clearRememberedAccount()
    }

    ElMessage.success('登录成功')

    // 按角色跳转到对应工作端
    if (userStore.isAdmin || userStore.isStaff) {
      router.push('/dashboard')
    } else {
      router.push('/customer/tickets')
    }
  } catch (error) {
    // 锁定提示：兼容 HTTP 423 与响应体业务码 423 两种形式。
    // 其余错误（密码错误等）统一由 request.js 拦截器弹出，这里不再重复 toast
    const status = error.response?.status
    const bizCode = error.response?.data?.code
    const msg = error.response?.data?.message
    if (status === 423 || bizCode === 423 || (msg || '').includes('锁定')) {
      lockedMsg.value = msg || '账号已被锁定，请稍后再试'
    }
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
/* ===================== 页面容器与背景装饰 ===================== */
.login-page {
  position: relative;
  width: 100%;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px 24px;
  /* 浅灰基调 + 三团极淡的彩色光晕。
     这层色彩是磨砂效果的前提——纯白底上做模糊看不出任何变化。
     纯 CSS 渐变，无图片无动画，开销可忽略。 */
  background:
    radial-gradient(900px 620px at 12% 4%, rgba(37, 99, 235, .42) 0%, transparent 62%),
    radial-gradient(760px 560px at 92% 96%, rgba(8, 145, 178, .28) 0%, transparent 60%),
    radial-gradient(680px 480px at 78% 12%, rgba(76, 112, 255, .24) 0%, transparent 58%),
    linear-gradient(135deg, #071326 0%, #0b1d3a 48%, #071a2b 100%);
  overflow: hidden;
}

/* 网格线：营造技术感，纯 CSS 重复渐变，不消耗额外资源。
   浅色底上网格线要用深色半透明（原来是浅色，在白底上完全看不见） */
.bg-grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(155, 197, 255, 0.12) 1px, transparent 1px),
    linear-gradient(90deg, rgba(155, 197, 255, 0.12) 1px, transparent 1px);
  background-size: 46px 46px;
  /* 上下淡出，避免网格线在边缘生硬截断 */
  mask-image: linear-gradient(180deg, transparent, #000 22%, #000 78%, transparent);
  -webkit-mask-image: linear-gradient(180deg, transparent, #000 22%, #000 78%, transparent);
  pointer-events: none;
}

/* 光斑：大半径径向渐变，为磨砂卡片提供可被"折射"的色彩层次 */
.bg-glow {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
}

.bg-glow--primary {
  width: 520px;
  height: 520px;
  top: -170px;
  left: -110px;
  background: radial-gradient(circle, rgba(37, 99, 235, 0.32) 0%, rgba(37, 99, 235, .10) 34%, transparent 70%);
}

.bg-glow--cyan {
  width: 460px;
  height: 460px;
  right: -140px;
  bottom: -160px;
  background: radial-gradient(circle, rgba(8, 145, 178, 0.30) 0%, rgba(8, 145, 178, .08) 38%, transparent 70%);
}

.hero-beacon {
  position: absolute;
  width: 460px;
  height: 460px;
  right: 6%;
  top: 50%;
  transform: translate(50%, -50%);
  border-radius: 50%;
  pointer-events: none;
  background: radial-gradient(circle at 50% 50%, rgba(79, 154, 255, .20) 0 3%, rgba(79, 154, 255, .07) 18%, transparent 58%);
  filter: blur(.2px);
  opacity: .95;
  z-index: 0;
}

.beacon-core {
  position: absolute;
  left: 50%; top: 50%;
  width: 18px; height: 18px;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 18px 7px rgba(37, 99, 235, .56), 0 0 70px 18px rgba(8, 145, 178, .28);
  animation: beacon-pulse 3.8s ease-in-out infinite;
}

.beacon-ring {
  position: absolute;
  inset: 16%;
  border: 1px solid rgba(37, 99, 235, .28);
  border-radius: 50%;
  transform: rotate(-20deg) scaleY(.34);
  box-shadow: 0 0 30px rgba(37, 99, 235, .12);
  animation: beacon-spin 18s linear infinite;
}

.beacon-ring--two { inset: 7%; transform: rotate(58deg) scaleY(.23); border-color: rgba(8, 145, 178, .24); animation-duration: 25s; animation-direction: reverse; }

@keyframes beacon-pulse { 0%, 100% { transform: translate(-50%, -50%) scale(.78); opacity: .72; } 50% { transform: translate(-50%, -50%) scale(1.2); opacity: 1; } }
@keyframes beacon-spin { to { transform: rotate(340deg) scaleY(.34); } }

.bg-ribbon {
  position: absolute;
  width: 72vw;
  height: 160px;
  left: 14vw;
  top: 92%;
  border-radius: 50%;
  border: 1px solid rgba(37, 99, 235, .16);
  background: linear-gradient(90deg, transparent, rgba(37, 99, 235, .10), rgba(8, 145, 178, .10), transparent);
  filter: blur(18px);
  transform: rotate(-6deg);
  opacity: .85;
  pointer-events: none;
  animation: ribbon-sweep 17s ease-in-out infinite alternate;
  z-index: 0;
}

@keyframes ribbon-sweep {
  from { transform: translate3d(-4%, 10px, 0) rotate(-8deg) scale(.94); }
  to { transform: translate3d(5%, -12px, 0) rotate(-4deg) scale(1.06); }
}

/* 结构化粒子层：四档大小和速度形成前景/中景/背景深度。
   z-index:2 抬到内容层（.login-wrapper z-index:1）之上，让星点作为
   前景漂浮在内容间隙，而不是被卡片和文字盖住；pointer-events:none 不挡交互。 */
.particle-field {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  opacity: 1;
  z-index: 2;
}

.particle {
  --x: 50vw;
  --y: 50vh;
  --s: 3px;
  position: absolute;
  left: var(--x);
  top: var(--y);
  width: var(--s);
  height: var(--s);
  border-radius: 50%;
  background: rgba(37, 99, 235, .82);
  box-shadow: 0 0 22px rgba(37, 99, 235, .72);
  animation: particle-drift 14s ease-in-out var(--delay, 0s) infinite alternate;
}

.particle:nth-child(3n) { --x: 8%; --y: 22%; }
.particle:nth-child(3n + 1) { --x: 86%; --y: 18%; }
.particle:nth-child(3n + 2) { --x: 72%; --y: 78%; }
.particle:nth-child(4n) { --s: 7px; background: rgba(8, 145, 178, .86); animation-duration: 19s; }
.particle:nth-child(5n) { --s: 2px; opacity: .6; animation-duration: 11s; }
.particle:nth-child(7n) { --x: 42%; --y: 8%; }

@keyframes particle-drift {
  0% { transform: translate3d(-18px, 12px, 0) scale(.8); opacity: .25; }
  55% { opacity: .72; }
  100% { transform: translate3d(22px, -18px, 0) scale(1.16); opacity: .9; }
}

/* 左右分栏容器 */
.login-wrapper {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 1080px;
  display: flex;
  align-items: stretch;
  gap: 56px;
}

/* ===================== 左侧：项目简介 ===================== */
.intro-panel {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 8px 0;
}

.brand {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 22px;
}

/* 品牌标记：纯主色，不用渐变。小尺寸元素上渐变反而显廉价 */
.brand-logo {
  width: 48px;
  height: 48px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 13px;
  color: #fff;
  background: var(--app-primary);
  box-shadow: 0 6px 18px rgba(37, 99, 235, 0.26);
}

.brand-name {
  margin: 0;
  font-size: 25px;
  font-weight: 600;
  /* 负字距：中文标题在大字号下收紧才利落 */
  letter-spacing: -0.4px;
  color: var(--app-text);
}

.brand-en {
  margin: 5px 0 0;
  font-size: 12px;
  letter-spacing: 1.6px;
  text-transform: uppercase;
  color: var(--app-text-mute);
}

.intro-desc {
  margin: 0 0 28px;
  font-size: 14px;
  line-height: 1.9;
  color: var(--app-text-sub);
  max-width: 460px;
  color: rgba(224, 236, 255, .78);
}

.intro-panel .brand-name { color: #f4f8ff; }
.intro-panel .brand-en { color: rgba(173, 199, 234, .68); }
.intro-panel .stat-text { color: rgba(173, 199, 234, .72); }
.intro-panel .stat-num { color: #8cb8ff; text-shadow: 0 0 18px rgba(80, 147, 255, .38); }
.intro-stats { border-top-color: rgba(161, 195, 240, .22); }

/* 核心能力列表 */
.feature-list {
  list-style: none;
  margin: 0 0 32px;
  padding: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

/* 能力卡片：挂 tex-b-glass-2（T2 内容卡档），在支持的浏览器上是半透明磨砂，
   不支持时回退为近不透明白底（见 theme.css 第 6 节） */
.feature-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--app-border);
  box-shadow: var(--app-shadow-xs);
  transition: border-color 0.2s ease, transform 0.2s ease, box-shadow 0.2s ease;
}

.feature-item:hover {
  border-color: rgba(37, 99, 235, 0.36);
  box-shadow: var(--app-shadow-sm);
  transform: translateY(-2px);
}

.feature-icon {
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  color: var(--app-primary);
  background: var(--app-primary-soft);
}

.feature-body {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.feature-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--app-text);
}

.feature-desc {
  font-size: 12px;
  line-height: 1.5;
  color: var(--app-text-mute);
}

/* 架构指标 */
.intro-stats {
  display: flex;
  gap: 40px;
  padding-top: 24px;
  border-top: 1px solid var(--app-border);
}

.stat-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

/* 指标数字：纯主色 + 负字距。
   原来的渐变文字在浅底上对比度不足，而且渐变用得太多反而没有重点 */
.stat-num {
  font-size: 24px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.5px;
  color: var(--app-primary);
}

.stat-text {
  font-size: 12px;
  color: var(--app-text-mute);
}

/* ===================== 右侧：登录卡片 ===================== */
.login-panel {
  width: 400px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
}

/* 登录卡片：磨砂的主要落点，走 T2 档。
   背景色由 .tex-b-glass-2 提供（支持时半透明+模糊，不支持时近不透明底），
   这里只负责描边、圆角和阴影。
   顶部 inset 高光是玻璃质感的关键细节——模拟光线打在玻璃上边缘。 */
.login-card {
  width: 100%;
  padding: 38px 34px 30px;
  border-radius: 18px;
  border: 1px solid rgba(255, 255, 255, 0.7);
  box-shadow:
    0 20px 50px rgba(16, 24, 40, 0.12),
    0 2px 8px rgba(16, 24, 40, 0.05),
    inset 0 1px 0 rgba(255, 255, 255, 0.9);
}

/* 流光环来自 theme.css 的 .tex-b-ring（全局 B 档单元），
   这里只把它抬到卡片内容之上，并保证它不吃鼠标事件 */
.login-card.tex-b-ring::after {
  z-index: 1;
  pointer-events: none;
}

/* 深色壳上的星场：换成高亮淡青点阵。
   浅色点阵铺在深底上等于看不见，所以同一套结构配两套颜色，关键帧共用。 */
.login-page .tex-b-stars {
  background-image:
    radial-gradient(1.5px 1.5px at 18% 26%, rgba(191, 232, 255, .78), transparent 60%),
    radial-gradient(2px 2px at 70% 58%, rgba(122, 190, 255, .62), transparent 60%),
    radial-gradient(1.5px 1.5px at 44% 84%, rgba(191, 232, 255, .52), transparent 60%),
    radial-gradient(2.5px 2.5px at 86% 16%, rgba(139, 200, 255, .46), transparent 60%);
  background-size: 180px 180px, 240px 240px, 210px 210px, 300px 300px;
}

.card-head {
  margin-bottom: 26px;
}

.card-title {
  margin: 0;
  font-size: 21px;
  font-weight: 600;
  letter-spacing: -0.3px;
  color: var(--app-text);
}

.card-sub {
  margin: 7px 0 0;
  font-size: 13px;
  color: var(--app-text-mute);
}

.login-form :deep(.el-input__wrapper),
.login-form :deep(.el-select__wrapper) {
  border-radius: 9px;
  padding: 4px 12px;
  min-height: 44px;
}

.lock-alert {
  margin-bottom: 18px;
}

/* 记住密码 / 忘记密码 一行两端对齐 */
.form-extra {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20px;
}

.forgot-link {
  font-size: 13px;
}

/* 主按钮：纯色。渐变按钮是"廉价感"最常见的来源之一 */
.login-btn {
  width: 100%;
  height: 46px;
  border-radius: 9px;
  font-size: 15px;
  font-weight: 500;
  letter-spacing: 4px;
  border: none;
  background: var(--app-primary);
  box-shadow: 0 4px 14px rgba(37, 99, 235, 0.28);
}

.login-btn:hover {
  background: var(--app-primary-hover);
  box-shadow: 0 6px 18px rgba(37, 99, 235, 0.34);
}

.card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
  padding-top: 18px;
  border-top: 1px solid var(--app-border);
  font-size: 12px;
}

.demo-account {
  color: var(--app-text-mute);
  font-family: 'Consolas', 'Monaco', monospace;
}

/* ===================== 响应式：窄屏隐藏左侧简介 ===================== */
@media (max-width: 900px) {
  .login-wrapper {
    max-width: 420px;
    gap: 0;
  }

  /* 空间不足时优先保证登录功能可用 */
  .intro-panel {
    display: none;
  }

  .login-panel {
    width: 100%;
  }
}
</style>
