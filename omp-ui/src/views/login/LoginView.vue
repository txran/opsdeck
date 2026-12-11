<template>
  <div class="login-page">
    <el-card class="login-card">
      <div class="brand">
        <div class="logo">OMP</div>
        <div>
          <div class="title">微服务运维管理平台</div>
          <div class="muted">内网环境 · 请使用平台账号登录</div>
        </div>
      </div>

      <el-form v-if="step === 1" label-position="top" @submit.prevent="submitLogin">
        <el-form-item label="用户名">
          <el-input v-model="form.username" size="large" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            size="large"
            show-password
            autocomplete="current-password"
            @keyup.enter="submitLogin"
          />
        </el-form-item>
        <el-button type="primary" size="large" class="submit" :loading="loading" @click="submitLogin">
          登录
        </el-button>
      </el-form>

      <el-form v-else label-position="top" @submit.prevent="submitScope">
        <div class="scope-tip">请选择本次登录的部门和环境</div>
        <el-form-item label="部门 / 环境">
          <el-select v-model="selectedScope" size="large" class="scope-select" placeholder="请选择">
            <el-option
              v-for="scope in auth.scopes"
              :key="scopeKey(scope)"
              :label="`${scope.departmentName} / ${scope.environmentName}`"
              :value="scopeKey(scope)"
            />
          </el-select>
        </el-form-item>
        <div class="actions">
          <el-button size="large" @click="step = 1">返回</el-button>
          <el-button type="primary" size="large" :loading="loading" @click="submitScope">
            进入平台
          </el-button>
        </div>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../../store/auth'
import { encryptPassword, newNonce } from '../../utils/crypto'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const step = ref(1)
const loading = ref(false)
const preAuthToken = ref('')
const selectedScope = ref('')
const form = reactive({ username: '', password: '' })

async function submitLogin() {
  if (!form.username || !form.password) {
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
    if (result.needScope) {
      preAuthToken.value = result.preAuthToken
      step.value = 2
      if (auth.scopes.length === 1) {
        selectedScope.value = scopeKey(auth.scopes[0])
      }
    } else {
      finishLogin()
    }
  } finally {
    loading.value = false
  }
}

async function submitScope() {
  if (!selectedScope.value) {
    ElMessage.warning('请选择部门与环境')
    return
  }
  loading.value = true
  try {
    const [departmentId, environmentId] = selectedScope.value.split(':')
    await auth.selectScope(preAuthToken.value, departmentId, environmentId)
    finishLogin()
  } finally {
    loading.value = false
  }
}

function finishLogin() {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
  router.replace(redirect)
}

function scopeKey(scope) {
  return `${scope.departmentId}:${scope.environmentId}`
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #1f2d3d 0%, #2f4b66 100%);
}

.login-card {
  width: 420px;
  padding: 8px 12px 16px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 24px;
}

.logo {
  width: 52px;
  height: 52px;
  border-radius: 12px;
  background: #1f2d3d;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  letter-spacing: 1px;
}

.title {
  font-size: 18px;
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}

.submit,
.scope-select {
  width: 100%;
}

.scope-tip {
  margin-bottom: 16px;
  color: #606266;
}

.actions {
  display: flex;
  gap: 12px;
}

.actions .el-button {
  flex: 1;
}
</style>