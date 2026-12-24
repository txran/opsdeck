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

      <el-form label-position="top" @submit.prevent="handleSubmit">
        <el-form-item label="用户名">
          <el-input
            v-model="form.username"
            size="large"
            autocomplete="username"
            @input="onCredentialChange"
          />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            size="large"
            show-password
            autocomplete="current-password"
            @input="onCredentialChange"
            @keyup.enter="handleSubmit"
          />
        </el-form-item>
        <el-form-item label="部门">
          <el-select
            v-model="form.departmentId"
            size="large"
            class="scope-select"
            :disabled="!verified"
            :placeholder="verified ? '请选择部门' : '请先验证用户名和密码'"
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

        <div class="login-tip" :class="{ verified }">
          <template v-if="verified">账号验证成功，请选择部门与环境后再次点击“登录”。</template>
          <template v-else>输入用户名和密码后点击“登录”，验证通过后选择部门与环境，再次点击“登录”进入平台。</template>
        </div>

        <div v-if="verified && auth.superAdmin" class="manage-row">
          <el-button link type="primary" @click="openOrgManage">管理部门与环境</el-button>
        </div>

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
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../../store/auth'
import { encryptPassword, newNonce } from '../../utils/crypto'
import { environmentLabel } from '../../utils/scope'
import OrgManagePanel from '../../components/OrgManagePanel.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const verified = ref(false)
const loading = ref(false)
const orgVisible = ref(false)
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
  if (!verified.value) return '请先验证用户名和密码'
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

function openOrgManage() {
  orgVisible.value = true
}

async function reloadScopes() {
  await auth.fetchScopes()
  if (!verified.value) return
  const deptExists = departmentOptions.value.some(
    (dept) => String(dept.id) === String(form.departmentId)
  )
  if (!deptExists) {
    form.departmentId = null
    form.environmentId = null
    applyDefaultScope()
    return
  }
  const envExists = environmentOptions.value.some(
    (env) => String(env.id) === String(form.environmentId)
  )
  if (!envExists) {
    applyDefaultEnvironment()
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

.login-tip {
  margin: -4px 0 16px;
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}

.login-tip.verified {
  color: #67c23a;
}

.manage-row {
  margin: -8px 0 12px;
}
</style>
