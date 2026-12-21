<template>
  <div class="login-page">
    <el-card class="login-card">
      <div class="brand">
        <div class="logo">OPS</div>
        <div>
          <div class="title">OpsDeck 微服务运维管理平台</div>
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
              :label="scopeLabel(scope)"
              :value="scopeKey(scope)"
            />
          </el-select>
        </el-form-item>
        <div v-if="auth.superAdmin" class="manage-row">
          <el-button link type="primary" @click="openOrgManage">管理部门与环境</el-button>
        </div>
        <div class="actions">
          <el-button size="large" @click="step = 1">返回</el-button>
          <el-button type="primary" size="large" :loading="loading" @click="submitScope">
            进入平台
          </el-button>
        </div>
      </el-form>
    </el-card>

    <el-dialog v-model="orgVisible" title="部门与环境管理" width="960px" top="6vh" destroy-on-close>
      <OrgManagePanel @changed="reloadScopes" />
      <template #footer>
        <el-button type="primary" @click="orgVisible = false">完成</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../../store/auth'
import { encryptPassword, newNonce } from '../../utils/crypto'
import { scopeKey, scopeLabel } from '../../utils/scope'
import OrgManagePanel from '../../components/OrgManagePanel.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const step = ref(1)
const loading = ref(false)
const selectedScope = ref('')
const orgVisible = ref(false)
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
      step.value = 2
      selectedScope.value = ''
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
    await auth.selectScope(departmentId, environmentId)
    finishLogin()
  } finally {
    loading.value = false
  }
}

function openOrgManage() {
  orgVisible.value = true
}

async function reloadScopes() {
  await auth.fetchScopes()
  const exists = auth.scopes.some((scope) => scopeKey(scope) === selectedScope.value)
  if (!exists) {
    selectedScope.value = ''
  }
}

function finishLogin() {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
  router.replace(redirect)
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

.manage-row {
  margin: -8px 0 12px;
}

.actions {
  display: flex;
  gap: 12px;
}

.actions .el-button {
  flex: 1;
}
</style>
