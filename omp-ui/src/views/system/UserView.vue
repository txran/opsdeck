<template>
  <div class="page" v-loading="loading">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span class="grow">用户管理</span>
          <el-input v-model="keyword" placeholder="用户名 / 姓名" clearable style="width: 220px" @keyup.enter="load" />
          <el-button @click="load">查询</el-button>
          <el-button type="primary" @click="openCreate">新建用户</el-button>
        </div>
      </template>

      <el-table :data="rows" border size="small">
        <el-table-column prop="username" label="用户名" width="150" />
        <el-table-column prop="displayName" label="姓名" min-width="140" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'" size="small">
              {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="待改密" width="100">
          <template #default="{ row }">{{ row.mustChangePassword ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column prop="lastLoginTime" label="最后登录" width="170" />
        <el-table-column label="操作" width="300">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="warning" @click="openReset(row)">重置密码</el-button>
            <el-button link :type="row.status === 'ENABLED' ? 'warning' : 'success'" @click="toggle(row)">
              {{ row.status === 'ENABLED' ? '禁用' : '启用' }}
            </el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pager"
        background
        layout="total, prev, pager, next"
        :total="total"
        :page-size="pageSize"
        :current-page="pageNum"
        @current-change="changePage"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑用户' : '新建用户'" width="680px">
      <el-form label-width="100px">
        <el-form-item label="用户名">
          <el-input v-model="form.username" :disabled="!!form.id" />
        </el-form-item>
        <el-form-item label="姓名">
          <el-input v-model="form.displayName" />
        </el-form-item>
        <el-form-item label="初始密码" v-if="!form.id">
          <el-input v-model="form.password" type="password" show-password />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple style="width: 100%">
            <el-option v-for="role in roles" :key="role.id" :label="role.roleName" :value="role.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="授权范围">
          <el-select v-model="form.scopes" multiple filterable style="width: 100%" placeholder="选择（部门, 环境）">
            <el-option
              v-for="scope in scopeOptions"
              :key="scope.value"
              :label="`${scope.departmentName} / ${scope.environmentName}`"
              :value="scope.value"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resetVisible" title="重置密码" width="460px">
      <el-form label-width="100px">
        <el-form-item label="新密码">
          <el-input v-model="resetPassword" type="password" show-password />
        </el-form-item>
      </el-form>
      <div class="muted">重置后用户下次登录必须修改密码。</div>
      <template #footer>
        <el-button @click="resetVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitReset">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createUser, deleteUser, deptTree, envList, resetUserPassword, roleList,
  setUserStatus, updateUser, userDetail, userPage
} from '../../api/system'
import { encryptPassword } from '../../utils/crypto'

function passwordProblem(password) {
  if (!password || password.length < 10) {
    return '密码至少 10 位'
  }
  let classes = 0
  if (/[a-z]/.test(password)) classes++
  if (/[A-Z]/.test(password)) classes++
  if (/[0-9]/.test(password)) classes++
  if (/[^a-zA-Z0-9]/.test(password)) classes++
  if (classes < 3) {
    return '密码需包含大小写字母、数字、特殊字符中的至少 3 类'
  }
  return ''
}

const loading = ref(false)
const saving = ref(false)
const keyword = ref('')
const rows = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = 20
const roles = ref([])
const scopeOptions = ref([])

const dialogVisible = ref(false)
const resetVisible = ref(false)
const resetPassword = ref('')
const resetUser = ref(null)
const form = reactive({ id: null, username: '', displayName: '', password: '', roleIds: [], scopes: [] })

async function load() {
  loading.value = true
  try {
    const page = await userPage({ keyword: keyword.value || undefined, pageNum: pageNum.value, pageSize })
    rows.value = page.list
    total.value = page.total
  } finally {
    loading.value = false
  }
}

async function loadOptions() {
  roles.value = await roleList()
  const departments = await deptTree()
  const options = []
  const walk = async (nodes) => {
    for (const dept of nodes) {
      if (dept.status === 'ENABLED') {
        const envs = await envList(dept.id)
        for (const env of envs) {
          if (env.status === 'ENABLED') {
            options.push({
              value: `${dept.id}:${env.id}`,
              departmentId: dept.id,
              environmentId: env.id,
              departmentName: dept.deptName,
              environmentName: env.envName
            })
          }
        }
      }
      if (dept.children?.length) await walk(dept.children)
    }
  }
  await walk(departments)
  scopeOptions.value = options
}

async function openCreate() {
  Object.assign(form, { id: null, username: '', displayName: '', password: '', roleIds: [], scopes: [] })
  dialogVisible.value = true
}

async function openEdit(row) {
  const detail = await userDetail(row.id)
  Object.assign(form, {
    id: detail.id,
    username: detail.username,
    displayName: detail.displayName,
    password: '',
    roleIds: detail.roleIds || [],
    scopes: (detail.scopes || []).map((s) => `${s.departmentId}:${s.environmentId}`)
  })
  dialogVisible.value = true
}

async function save() {
  if (!form.displayName || (!form.id && (!form.username || !form.password))) {
    ElMessage.warning('请填写用户名、姓名和初始密码')
    return
  }
  if (!form.id) {
    const problem = passwordProblem(form.password)
    if (problem) {
      ElMessage.warning(problem)
      return
    }
  }
  saving.value = true
  try {
    const scopes = form.scopes.map((value) => {
      const [departmentId, environmentId] = value.split(':')
      return { departmentId, environmentId }
    })
    if (form.id) {
      await updateUser({
        id: form.id,
        displayName: form.displayName,
        roleIds: form.roleIds,
        scopes
      })
    } else {
      await createUser({
        username: form.username,
        displayName: form.displayName,
        passwordCipher: await encryptPassword(form.password),
        roleIds: form.roleIds,
        scopes
      })
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function toggle(row) {
  await setUserStatus(row.id, row.status !== 'ENABLED')
  await load()
}

async function remove(row) {
  await ElMessageBox.confirm(`确认删除用户「${row.username}」？`, '提示', { type: 'warning' })
  await deleteUser(row.id)
  ElMessage.success('已删除')
  await load()
}

function openReset(row) {
  resetUser.value = row
  resetPassword.value = ''
  resetVisible.value = true
}

async function submitReset() {
  if (!resetPassword.value) {
    ElMessage.warning('请输入新密码')
    return
  }
  const problem = passwordProblem(resetPassword.value)
  if (problem) {
    ElMessage.warning(problem)
    return
  }
  saving.value = true
  try {
    await resetUserPassword({
      id: resetUser.value.id,
      passwordCipher: await encryptPassword(resetPassword.value)
    })
    ElMessage.success('已重置，用户下次登录需改密')
    resetVisible.value = false
  } finally {
    saving.value = false
  }
}

function changePage(page) {
  pageNum.value = page
  load()
}

onMounted(async () => {
  await loadOptions()
  await load()
})
</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
}

.grow {
  flex: 1;
  font-weight: 600;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}

.muted {
  color: #909399;
  font-size: 12px;
}
</style>