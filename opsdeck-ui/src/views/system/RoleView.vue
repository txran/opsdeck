<template>
  <PageContainer description="维护角色及其权限分配">
    <QueryTable ref="tableRef" :columns="columns" :fetch="fetchRoles" :query="query" row-key="id">
      <template #search="{ query: searchQuery }">
        <el-form-item label="关键词">
          <el-input v-model="searchQuery.keyword" placeholder="角色编码 / 名称" clearable />
        </el-form-item>
      </template>

      <template #toolbar>
        <el-button type="primary" @click="openCreate">新建角色</el-button>
      </template>

      <template #builtIn="{ row }">
        <StatusTag :map="ROLE_TYPE" :value="row.builtIn ? 'BUILT_IN' : 'CUSTOM'" />
      </template>
      <template #status="{ row }">
        <StatusTag :map="ENABLE_STATUS" :value="row.status" />
      </template>
      <template #actions="{ row }">
        <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
        <el-button link type="primary" @click="openPermissions(row)">分配权限</el-button>
        <el-button
          link
          :type="row.status === 'ENABLED' ? 'warning' : 'success'"
          :disabled="row.builtIn"
          @click="toggle(row)"
        >
          {{ row.status === 'ENABLED' ? '禁用' : '启用' }}
        </el-button>
        <el-button link type="danger" :disabled="row.builtIn" @click="remove(row)">删除</el-button>
      </template>
    </QueryTable>

    <FormDialog
      v-model="dialogVisible"
      :title="form.id ? '编辑角色' : '新建角色'"
      :submit="save"
      :form-ref="formRef"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="角色编码" prop="roleCode">
          <el-input v-model="form.roleCode" :disabled="!!form.id" placeholder="如 OPS，创建后不可修改" />
        </el-form-item>
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="form.roleName" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.roleDesc" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" />
        </el-form-item>
      </el-form>
    </FormDialog>

    <FormDialog v-model="permissionVisible" title="分配权限" :width="560" :submit="savePermissions">
      <el-tree
        ref="permissionTreeRef"
        :data="permissions"
        show-checkbox
        check-strictly
        node-key="id"
        :props="{ label: 'permName', children: 'children' }"
        default-expand-all
      />
    </FormDialog>
  </PageContainer>
</template>

<script setup>
import { nextTick, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createRole, deleteRole, permissionTree, roleDetail, rolePage,
  setRoleStatus, updateRole, updateRolePermissions
} from '../../api/system'
import { ENABLE_STATUS, ROLE_TYPE } from '../../constants/status'
import PageContainer from '../../components/PageContainer.vue'
import QueryTable from '../../components/QueryTable.vue'
import FormDialog from '../../components/FormDialog.vue'
import StatusTag from '../../components/StatusTag.vue'

const tableRef = ref()
const formRef = ref()
const permissionTreeRef = ref()
const dialogVisible = ref(false)
const permissionVisible = ref(false)
const permissions = ref([])
const editingRoleId = ref(null)
const query = reactive({ keyword: '' })
const form = reactive({ id: null, roleCode: '', roleName: '', roleDesc: '', sort: 0 })

const rules = {
  roleCode: [{ required: true, message: '请输入角色编码', trigger: 'blur' }],
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }]
}

const columns = [
  { prop: 'roleCode', label: '角色编码', width: 180, mono: true },
  { prop: 'roleName', label: '角色名称', minWidth: 160 },
  { prop: 'roleDesc', label: '说明', minWidth: 200 },
  { prop: 'builtIn', label: '类型', width: 100, showOverflowTooltip: false },
  { prop: 'status', label: '状态', width: 100, showOverflowTooltip: false },
  { prop: 'actions', label: '操作', width: 320, fixed: 'right', showOverflowTooltip: false }
]

async function fetchRoles({ pageNum, pageSize, ...filters }) {
  return rolePage({ ...filters, pageNum, pageSize })
}

function openCreate() {
  Object.assign(form, { id: null, roleCode: '', roleName: '', roleDesc: '', sort: 0 })
  dialogVisible.value = true
}

function openEdit(row) {
  Object.assign(form, {
    id: row.id,
    roleCode: row.roleCode,
    roleName: row.roleName,
    roleDesc: row.roleDesc || '',
    sort: row.sort || 0
  })
  dialogVisible.value = true
}

async function save() {
  if (form.id) {
    await updateRole({ id: form.id, roleName: form.roleName, roleDesc: form.roleDesc, sort: form.sort })
  } else {
    await createRole({
      roleCode: form.roleCode,
      roleName: form.roleName,
      roleDesc: form.roleDesc,
      sort: form.sort
    })
  }
  ElMessage.success('已保存')
  tableRef.value?.reload()
}

async function toggle(row) {
  await setRoleStatus(row.id, row.status !== 'ENABLED')
  tableRef.value?.reload()
}

async function remove(row) {
  await ElMessageBox.confirm(`确认删除角色「${row.roleName}」？`, '提示', { type: 'warning' })
  await deleteRole(row.id)
  ElMessage.success('已删除')
  tableRef.value?.reload()
}

async function openPermissions(row) {
  editingRoleId.value = row.id
  if (!permissions.value.length) {
    permissions.value = await permissionTree()
  }
  const detail = await roleDetail(row.id)
  permissionVisible.value = true
  await nextTick()
  permissionTreeRef.value?.setCheckedKeys(detail.permissionIds || [])
}

async function savePermissions() {
  await updateRolePermissions({
    roleId: editingRoleId.value,
    permissionIds: permissionTreeRef.value?.getCheckedKeys() || []
  })
  ElMessage.success('权限已保存')
}

</script>
