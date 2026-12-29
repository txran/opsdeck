<template>
  <PageContainer description="维护平台账号、角色与部门/环境授权范围">
    <QueryTable ref="tableRef" :columns="columns" :fetch="fetchUsers" :query="query" row-key="id">
      <template #search="{ query: searchQuery }">
        <el-form-item label="关键词">
          <el-input v-model="searchQuery.keyword" placeholder="用户名 / 姓名" clearable />
        </el-form-item>
      </template>

      <template #toolbar>
        <el-button type="primary" @click="openCreate">新建用户</el-button>
      </template>

      <template #status="{ row }">
        <StatusTag :map="ENABLE_STATUS" :value="row.status" />
      </template>
      <template #mustChangePassword="{ row }">{{ row.mustChangePassword ? '是' : '否' }}</template>
      <template #actions="{ row }">
        <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
        <el-button link type="warning" @click="openReset(row)">重置密码</el-button>
        <el-button link :type="row.status === 'ENABLED' ? 'warning' : 'success'" @click="toggle(row)">
          {{ row.status === 'ENABLED' ? '禁用' : '启用' }}
        </el-button>
        <el-button link type="danger" @click="remove(row)">删除</el-button>
      </template>
    </QueryTable>

    <FormDialog
      v-model="dialogVisible"
      :title="form.id ? '编辑用户' : '新建用户'"
      :width="680"
      :submit="save"
      :form-ref="formRef"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" :disabled="!!form.id" />
        </el-form-item>
        <el-form-item label="姓名" prop="displayName">
          <el-input v-model="form.displayName" />
        </el-form-item>
        <el-form-item v-if="!form.id" label="初始密码" prop="password">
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
    </FormDialog>

    <FormDialog
      v-model="resetVisible"
      title="重置密码"
      width="sm"
      :submit="submitReset"
      :form-ref="resetFormRef"
    >
      <el-form ref="resetFormRef" :model="resetForm" :rules="resetRules" label-width="100px">
        <el-form-item label="新密码" prop="password">
          <el-input v-model="resetForm.password" type="password" show-password />
        </el-form-item>
      </el-form>
      <div class="form-help">重置后用户下次登录必须修改密码。</div>
    </FormDialog>
  </PageContainer>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createUser, deleteUser, deptTree, envList, resetUserPassword, roleList,
  setUserStatus, updateUser, userDetail, userPage
} from '../../api/system'
import { encryptPassword } from '../../utils/crypto'
import { ENABLE_STATUS } from '../../constants/status'
import PageContainer from '../../components/PageContainer.vue'
import QueryTable from '../../components/QueryTable.vue'
import FormDialog from '../../components/FormDialog.vue'
import StatusTag from '../../components/StatusTag.vue'

const tableRef = ref()
const formRef = ref()
const resetFormRef = ref()
const dialogVisible = ref(false)
const resetVisible = ref(false)
const resetUser = ref(null)
const roles = ref([])
const scopeOptions = ref([])

const query = reactive({ keyword: '' })
const form = reactive({ id: null, username: '', displayName: '', password: '', roleIds: [], scopes: [] })
const resetForm = reactive({ password: '' })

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

function passwordValidator(rule, value, callback) {
  const problem = passwordProblem(value)
  problem ? callback(new Error(problem)) : callback()
}

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  displayName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  password: [{ validator: passwordValidator, trigger: 'blur' }]
}

const resetRules = {
  password: [{ validator: passwordValidator, trigger: 'blur' }]
}

const columns = [
  { prop: 'username', label: '用户名', width: 150 },
  { prop: 'displayName', label: '姓名', minWidth: 140 },
  { prop: 'status', label: '状态', width: 100, showOverflowTooltip: false },
  { prop: 'mustChangePassword', label: '待改密', width: 100 },
  { prop: 'lastLoginTime', label: '最后登录', width: 170, mono: true },
  { prop: 'actions', label: '操作', width: 300, fixed: 'right', showOverflowTooltip: false }
]

async function fetchUsers({ pageNum, pageSize, ...filters }) {
  return userPage({ ...filters, pageNum, pageSize })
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

function openCreate() {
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
  const scopes = form.scopes.map((value) => {
    const [departmentId, environmentId] = value.split(':')
    return { departmentId, environmentId }
  })
  if (form.id) {
    await updateUser({ id: form.id, displayName: form.displayName, roleIds: form.roleIds, scopes })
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
  tableRef.value?.reload()
}

async function toggle(row) {
  await setUserStatus(row.id, row.status !== 'ENABLED')
  tableRef.value?.reload()
}

async function remove(row) {
  await ElMessageBox.confirm(`确认删除用户「${row.username}」？`, '提示', { type: 'warning' })
  await deleteUser(row.id)
  ElMessage.success('已删除')
  tableRef.value?.reload()
}

function openReset(row) {
  resetUser.value = row
  resetForm.password = ''
  resetVisible.value = true
}

async function submitReset() {
  await resetUserPassword({
    id: resetUser.value.id,
    passwordCipher: await encryptPassword(resetForm.password)
  })
  ElMessage.success('已重置，用户下次登录需改密')
}

onMounted(loadOptions)
</script>

<style scoped>
.form-help {
  margin-top: var(--od-space-2);
  color: var(--od-text-secondary);
  font-size: 12px;
}
</style>
