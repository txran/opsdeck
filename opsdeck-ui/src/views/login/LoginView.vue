<template>
  <div class="login-page">
    <div class="canvas" aria-hidden="true">
      <svg class="blueprint" viewBox="0 0 1200 560" fill="none" xmlns="http://www.w3.org/2000/svg">
        <!-- 服务器 -->
        <g class="blueprint-node">
          <rect x="70" y="200" width="180" height="160" rx="14" />
          <path class="blueprint-slot" d="M96 236H224M96 272H224M96 308H224M96 344H224" />
          <path class="blueprint-led" d="M102 236h10M102 272h10M102 308h10M102 344h10" />
          <text x="70" y="396">服务器</text>
        </g>

        <!-- 服务与版本 -->
        <g class="blueprint-node blueprint-node-accent">
          <rect x="495" y="160" width="210" height="240" rx="14" />
          <path class="blueprint-slot" d="M525 200H675M525 240H675M525 280H675M525 320H675M525 360H675" />
          <path class="blueprint-led" d="M531 200h10M531 240h10M531 280h10M531 320h10M531 360h10" />
          <text x="495" y="436">服务 / 版本</text>
        </g>

        <!-- 实例 -->
        <g class="blueprint-node">
          <rect x="950" y="220" width="180" height="120" rx="14" />
          <path class="blueprint-slot" d="M976 256H1104M976 292H1104M976 328H1104" />
          <path class="blueprint-led" d="M982 256h10M982 292h10M982 328h10" />
          <text x="950" y="376">实例</text>
        </g>

        <!-- 连线 -->
        <g class="blueprint-link">
          <path d="M250 280H495" />
          <path d="M705 280H950" />
          <circle cx="372" cy="280" r="5" />
          <circle cx="828" cy="280" r="5" />
        </g>
      </svg>
    </div>

    <div class="login-shell">
      <header class="brand">
        <span class="brand-mark">OD</span>
        <span class="brand-name">OpsDeck</span>
        <span class="brand-divider" aria-hidden="true" />
        <span class="brand-sub">微服务运维管理平台</span>
      </header>

      <section class="login-card">
        <div class="card-head">
          <h1>登录</h1>
          <p>使用平台账号登录，验证后选择本次会话的部门与环境。</p>
        </div>

        <ol class="steps" aria-label="登录步骤">
          <li :class="{ active: !verified, done: verified }">
            <span class="step-no">01</span>
            <span class="step-name">验证账号</span>
          </li>
          <li :class="{ active: verified }">
            <span class="step-no">02</span>
            <span class="step-name">选择范围</span>
          </li>
        </ol>

        <el-form label-position="top" class="login-form" @submit.prevent="handleSubmit">
          <el-form-item label="用户名">
            <el-input
              v-model="form.username"
              size="large"
              placeholder="请输入用户名"
              autocomplete="username"
              :prefix-icon="User"
              @input="onCredentialChange"
            />
          </el-form-item>

          <el-form-item label="密码">
            <el-input
              v-model="form.password"
              type="password"
              size="large"
              placeholder="请输入密码"
              show-password
              autocomplete="current-password"
              :prefix-icon="Lock"
              @input="onCredentialChange"
              @keyup.enter="handleSubmit"
            />
          </el-form-item>

          <div class="scope-fields" :class="{ ready: verified }">
            <el-form-item label="部门">
              <el-select
                v-model="form.departmentId"
                size="large"
                class="scope-select"
                :disabled="!verified"
                :placeholder="verified ? '请选择部门' : '先验证用户名和密码'"
                @change="onDepartmentChange"
              >
                <el-option
                  v-for="dept in departmentOptions"
                  :key="dept.id"
                  :label="dept.name"
                  :value="dept.id"
                />
              </el-select>
            </el-form-item>

            <el-form-item label="环境">
              <el-select
                v-model="form.environmentId"
                size="large"
                class="scope-select"
                :disabled="!verified || !form.departmentId"
                :placeholder="environmentPlaceholder"
              >
                <el-option
                  v-for="env in environmentOptions"
                  :key="env.id"
                  :label="env.name"
                  :value="env.id"
                />
              </el-select>
            </el-form-item>
          </div>

          <p class="login-tip" :class="{ verified }">
            <template v-if="verified">
              {{ form.username.trim() }} 已验证，选择部门与环境后再次点击“登录”。
            </template>
            <template v-else>
              登录分两步：先验证账号，再选择本次会话的部门与环境。
            </template>
          </p>

          <el-button
            type="primary"
            size="large"
            class="submit"
            :loading="loading"
            @click="handleSubmit"
          >
            登录
          </el-button>
        </el-form>
      </section>

      <footer class="page-foot">
        <span>内网专用</span>
        <span>口令 SM2 加密传输</span>
      </footer>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import { useAuthStore } from '../../store/auth'
import { encryptPassword, newNonce } from '../../utils/crypto'
import { environmentLabel } from '../../utils/scope'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const verified = ref(false)
const loading = ref(false)
const form = reactive({
  username: '',
  password: '',
  departmentId: null,
  environmentId: null
})

const departmentOptions = computed(() => {
  const map = new Map()
  auth.scopes.forEach((scope) => {
    if (!map.has(scope.departmentId)) {
      map.set(scope.departmentId, { id: scope.departmentId, name: scope.departmentName })
    }
  })
  return Array.from(map.values())
})

const environmentOptions = computed(() => {
  if (!form.departmentId) return []
  return auth.scopes
    .filter((scope) => String(scope.departmentId) === String(form.departmentId))
    .map((scope) => ({
      id: scope.environmentId,
      name: environmentLabel(scope)
    }))
})

const environmentPlaceholder = computed(() => {
  if (!verified.value) return '先验证用户名和密码'
  if (!form.departmentId) return '请先选择部门'
  return '请选择环境'
})

function onCredentialChange() {
  if (!verified.value) return
  verified.value = false
  form.departmentId = null
  form.environmentId = null
}

function applyDefaultScope() {
  const departments = departmentOptions.value
  if (departments.length === 1) {
    form.departmentId = departments[0].id
    applyDefaultEnvironment()
  } else {
    form.departmentId = null
    form.environmentId = null
  }
}

function applyDefaultEnvironment() {
  const environments = environmentOptions.value
  form.environmentId = environments.length === 1 ? environments[0].id : null
}

function onDepartmentChange() {
  applyDefaultEnvironment()
}

async function handleSubmit() {
  if (!verified.value) {
    await verifyCredentials()
    return
  }
  await submitScope()
}

async function verifyCredentials() {
  if (!form.username.trim() || !form.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  loading.value = true
  try {
    const passwordCipher = await encryptPassword(form.password)
    const result = await auth.login({
      username: form.username.trim(),
      passwordCipher,
      timestamp: Date.now(),
      nonce: newNonce()
    })
    if (!result.needScope) {
      finishLogin()
      return
    }
    verified.value = true
    applyDefaultScope()
    ElMessage.success('账号验证成功，请选择部门和环境')
  } finally {
    loading.value = false
  }
}

async function submitScope() {
  if (!form.departmentId || !form.environmentId) {
    ElMessage.warning('请选择部门和环境')
    return
  }
  loading.value = true
  try {
    await auth.selectScope(form.departmentId, form.environmentId)
    finishLogin()
  } finally {
    loading.value = false
  }
}

function finishLogin() {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
  router.replace(redirect)
}
</script>

<style scoped>
.login-page {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: var(--od-space-7) var(--od-space-4);
  overflow: hidden;
  background-color: var(--od-login-panel-bg);
  background-image:
    linear-gradient(var(--od-login-panel-grid) 1px, transparent 1px),
    linear-gradient(90deg, var(--od-login-panel-grid) 1px, transparent 1px);
  background-size: 56px 56px;
}

.login-page::before {
  content: '';
  position: absolute;
  top: 50%;
  left: 50%;
  width: 820px;
  height: 820px;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: radial-gradient(circle, var(--od-login-panel-glow), transparent 62%);
  pointer-events: none;
}

/* 背景蓝图：横跨整页，登录卡浮在其上 */
.canvas {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.blueprint {
  width: min(1200px, 150vw);
  height: auto;
}

.blueprint-node rect {
  fill: transparent;
  stroke: var(--od-login-panel-line);
  stroke-width: 1;
}

.blueprint-node-accent rect {
  fill: var(--od-login-panel-glow);
  stroke: var(--od-login-panel-accent);
}

.blueprint-slot {
  stroke: var(--od-login-panel-line);
  stroke-width: 1;
}

.blueprint-led {
  stroke: var(--od-login-panel-accent);
  stroke-width: 2;
}

.blueprint-node text {
  fill: var(--od-login-panel-muted);
  font-family: var(--od-font-mono);
  font-size: 11px;
  letter-spacing: 0.06em;
}

.blueprint-link path {
  stroke: var(--od-login-panel-line);
  stroke-width: 1;
  stroke-dasharray: 5 5;
}

.blueprint-link circle {
  fill: var(--od-login-panel-accent);
}

.login-shell {
  position: relative;
  width: 100%;
  max-width: 420px;
}

/* 品牌与页脚都在同一张深色画布上，卡片是画布中心的一块浅色工作面 */
.brand {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: var(--od-space-2) var(--od-space-3);
  margin-bottom: var(--od-space-5);
  color: var(--od-login-panel-text);
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border: 1px solid var(--od-login-panel-line);
  border-radius: var(--od-radius-md);
  color: var(--od-login-panel-accent);
  font-family: var(--od-font-mono);
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.brand-name {
  font-size: 18px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.brand-divider {
  width: 1px;
  height: 14px;
  background: var(--od-login-panel-line);
}

.brand-sub {
  color: var(--od-login-panel-muted);
  font-size: 13px;
}

.login-card {
  padding: var(--od-space-7) var(--od-space-7) var(--od-space-6);
  border-radius: var(--od-radius-xl);
  background: var(--od-bg-card);
  box-shadow: var(--od-shadow-overlay);
}

.card-head h1 {
  margin: 0;
  color: var(--od-text-primary);
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.card-head p {
  margin: var(--od-space-2) 0 0;
  color: var(--od-text-secondary);
  font-size: 13px;
  line-height: 1.7;
}

.steps {
  display: flex;
  gap: var(--od-space-6);
  margin: var(--od-space-5) 0;
  padding: 0 0 var(--od-space-4);
  border-bottom: 1px solid var(--od-border-color);
  list-style: none;
}

.steps li {
  display: flex;
  align-items: baseline;
  gap: var(--od-space-2);
  color: var(--od-text-muted);
  font-size: 13px;
}

.steps .step-no {
  font-family: var(--od-font-mono);
  font-size: 11px;
  letter-spacing: 0.06em;
}

.steps li.active {
  color: var(--od-text-primary);
  font-weight: 600;
}

.steps li.active .step-no {
  color: var(--od-color-primary);
}

.steps li.done {
  color: var(--od-color-success);
}

.steps li.done .step-no {
  color: var(--od-color-success);
}

.login-form :deep(.el-form-item) {
  margin-bottom: var(--od-space-5);
}

.scope-fields {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 var(--od-space-4);
  margin-top: var(--od-space-1);
  padding-top: var(--od-space-5);
  border-top: 1px dashed var(--od-border-color);
  transition: opacity 0.2s ease;
}

.scope-fields:not(.ready) {
  opacity: 0.72;
}

.scope-select,
.submit {
  width: 100%;
}

.login-tip {
  margin: calc(-1 * var(--od-space-2)) 0 var(--od-space-5);
  color: var(--od-text-secondary);
  font-size: 12px;
  line-height: 1.7;
}

.login-tip.verified {
  color: var(--od-color-success);
}

.submit {
  height: 44px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.page-foot {
  display: flex;
  justify-content: center;
  gap: var(--od-space-5);
  margin-top: var(--od-space-5);
  color: var(--od-login-panel-muted);
  font-size: 12px;
}

@media (max-width: 560px) {
  .login-page {
    padding: var(--od-space-5) var(--od-space-4);
  }

  .blueprint {
    width: 200vw;
    opacity: 0.5;
  }

  .login-card {
    padding: var(--od-space-6) var(--od-space-5);
  }
}

@media (max-width: 420px) {
  .scope-fields {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .scope-fields {
    transition: none;
  }
}
</style>
