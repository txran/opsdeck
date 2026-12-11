<template>
  <div class="page" v-loading="loading">
    <el-row :gutter="12">
      <el-col :span="6">
        <el-card class="tree-card">
          <template #header><span class="header">部门</span></template>
          <el-tree
            :data="departments"
            node-key="id"
            :props="{ label: 'deptName', children: 'children' }"
            default-expand-all
            highlight-current
            @node-click="selectDepartment"
          />
        </el-card>
      </el-col>
      <el-col :span="18">
        <el-card>
          <template #header>
            <div class="toolbar">
              <span class="grow">{{ current?.deptName || '请选择部门' }} / 环境</span>
              <el-button type="primary" :disabled="!current" @click="openCreate">新建环境</el-button>
              <el-button :icon="Refresh" @click="loadEnvs">刷新</el-button>
            </div>
          </template>
          <el-table :data="envs" border size="small">
            <el-table-column prop="envCode" label="编码" width="140" />
            <el-table-column prop="envName" label="名称" min-width="160" />
            <el-table-column prop="sort" label="排序" width="80" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'" size="small">
                  {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="220">
              <template #default="{ row }">
                <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
                <el-button link :type="row.status === 'ENABLED' ? 'warning' : 'success'" @click="toggle(row)">
                  {{ row.status === 'ENABLED' ? '禁用' : '启用' }}
                </el-button>
                <el-button link type="danger" @click="remove(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑环境' : '新建环境'" width="500px">
      <el-form label-width="90px">
        <el-form-item label="环境编码" v-if="!form.id">
          <el-input v-model="form.envCode" placeholder="如 uat，部门内唯一" />
        </el-form-item>
        <el-form-item label="环境名称">
          <el-input v-model="form.envName" />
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
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import {
  createEnv, deleteEnv, deptTree, envList, setEnvStatus, updateEnv
} from '../../api/system'

const loading = ref(false)
const saving = ref(false)
const departments = ref([])
const current = ref(null)
const envs = ref([])
const dialogVisible = ref(false)
const form = reactive({ id: null, envCode: '', envName: '', sort: 0 })

async function load() {
  loading.value = true
  try {
    departments.value = await deptTree()
    if (!current.value && departments.value.length) {
      selectDepartment(departments.value[0])
    } else if (current.value) {
      await loadEnvs()
    }
  } finally {
    loading.value = false
  }
}

async function selectDepartment(dept) {
  current.value = dept
  await loadEnvs()
}

async function loadEnvs() {
  if (!current.value) {
    envs.value = []
    return
  }
  envs.value = await envList(current.value.id)
}

function openCreate() {
  Object.assign(form, { id: null, envCode: '', envName: '', sort: 0 })
  dialogVisible.value = true
}

function openEdit(row) {
  Object.assign(form, { id: row.id, envCode: row.envCode, envName: row.envName, sort: row.sort || 0 })
  dialogVisible.value = true
}

async function save() {
  if (!form.envName || (!form.id && !form.envCode)) {
    ElMessage.warning('请填写环境编码和名称')
    return
  }
  saving.value = true
  try {
    if (form.id) {
      await updateEnv({ id: form.id, envName: form.envName, sort: form.sort })
    } else {
      await createEnv({
        departmentId: current.value.id,
        envCode: form.envCode,
        envName: form.envName,
        sort: form.sort
      })
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    await loadEnvs()
  } finally {
    saving.value = false
  }
}

async function toggle(row) {
  await setEnvStatus(row.id, row.status !== 'ENABLED')
  await loadEnvs()
}

async function remove(row) {
  await ElMessageBox.confirm(`确认删除环境「${row.envName}」？`, '提示', { type: 'warning' })
  await deleteEnv(row.id)
  ElMessage.success('已删除')
  await loadEnvs()
}

onMounted(load)
</script>

<style scoped>
.tree-card {
  min-height: 420px;
}

.header {
  font-weight: 600;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
}

.grow {
  flex: 1;
  font-weight: 600;
}
</style>