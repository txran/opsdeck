<template>
  <div class="page" v-loading="loading">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span class="grow">角色管理</span>
          <el-input v-model="keyword" placeholder="角色编码 / 名称" clearable style="width: 220px" @keyup.enter="load" />
          <el-button @click="load">查询</el-button>
          <el-button type="primary" @click="openCreate">新建角色</el-button>
        </div>
      </template>

      <el-table :data="rows" border size="small">
        <el-table-column prop="roleCode" label="角色编码" width="180" />
        <el-table-column prop="roleName" label="角色名称" min-width="160" />
        <el-table-column prop="roleDesc" label="说明" min-width="200" />
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <el-tag :type="row.builtIn ? 'warning' : 'info'" size="small">
              {{ row.builtIn ? '内置' : '自定义' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'" size="small">
              {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="320">
          <template #default="{ row }">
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

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑角色' : '新建角色'" width="560px">
      <el-form label-width="100px">
        <el-form-item label="角色编码">
          <el-input v-model="form.roleCode" :disabled="!!form.id" placeholder="如 OPS，创建后不可修改" />
        </el-form-item>
        <el-form-item label="角色名称">
          <el-input v-model="form.roleName" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.roleDesc" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="permissionVisible" title="分配权限" width="560px">
      <el-tree
        ref="permissionTreeRef"
        :data="permissions"
        show-checkbox
        check-strictly
        node-key="id"
        :props="{ label: 'permName', children: 'children' }"
        default-expand-all
      />
      <template #footer>
        <el-button @click="permissionVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePermissions">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createRole, deleteRole, permissionTree, roleDetail, rolePage,
  setRoleStatus, updateRole, updateRolePermissions
} from '../../api/system'

const loading = ref(false)
const saving = ref(false)
const keyword = ref('')
const rows = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = 20
const dialogVisible = ref(false)
const permissionVisible = ref(false)
const permissionTreeRef = ref(null)
const permissions = ref([])
const editingRoleId = ref(null)
const form = reactive({ id: null, roleCode: '', roleName: '', roleDesc: '', sort: 0 })

async function load() {
  loading.value = true
  try {
    const page = await rolePage({ keyword: keyword.value || undefined, pageNum: pageNum.value, pageSize })
    rows.value = page.list
    total.value = page.total
  } finally {
    loading.value = false
  }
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
  if (!form.roleName || (!form.id && !form.roleCode)) {
    ElMessage.warning('请填写角色编码和名称')
    return
  }
  saving.value = true
  try {
    if (form.id) {
      await updateRole({
        id: form.id,
        roleName: form.roleName,
        roleDesc: form.roleDesc,
        sort: form.sort
      })
    } else {
      await createRole({
        roleCode: form.roleCode,
        roleName: form.roleName,
        roleDesc: form.roleDesc,
        sort: form.sort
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
  await setRoleStatus(row.id, row.status !== 'ENABLED')
  await load()
}

async function remove(row) {
  await ElMessageBox.confirm(`确认删除角色「${row.roleName}」？`, '提示', { type: 'warning' })
  await deleteRole(row.id)
  ElMessage.success('已删除')
  await load()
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
  saving.value = true
  try {
    await updateRolePermissions({
      roleId: editingRoleId.value,
      permissionIds: permissionTreeRef.value?.getCheckedKeys() || []
    })
    ElMessage.success('权限已保存')
    permissionVisible.value = false
  } finally {
    saving.value = false
  }
}

function changePage(page) {
  pageNum.value = page
  load()
}

onMounted(load)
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
</style>