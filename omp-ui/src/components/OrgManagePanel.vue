<template>
  <div v-loading="loading">
    <el-row :gutter="12">
      <el-col :span="7">
        <el-card class="tree-card">
          <template #header>
            <div class="toolbar">
              <span class="grow">部门</span>
              <el-button type="primary" size="small" @click="openDeptCreate">新建部门</el-button>
            </div>
          </template>
          <el-tree
            :data="departments"
            node-key="id"
            :props="{ label: 'deptName', children: 'children' }"
            default-expand-all
            highlight-current
            :expand-on-click-node="false"
            @node-click="selectDepartment"
          />
          <div v-if="current" class="dept-actions">
            <span class="dept-name">{{ current.deptName }}</span>
            <el-button link type="primary" size="small" @click="openDeptEdit(current)">编辑</el-button>
            <el-button link :type="current.status === 'ENABLED' ? 'warning' : 'success'" size="small" @click="toggleDept(current)">
              {{ current.status === 'ENABLED' ? '禁用' : '启用' }}
            </el-button>
            <el-button link type="danger" size="small" :disabled="!current.parentId" @click="removeDept(current)">删除</el-button>
          </div>
          <div class="muted hint">新建部门会自动生成 dev 环境；顶级部门不能删除或禁用。</div>
        </el-card>
      </el-col>
      <el-col :span="17">
        <el-card>
          <template #header>
            <div class="toolbar">
              <span class="grow">{{ current?.deptName || '请选择部门' }} / 环境</span>
              <el-button type="primary" :disabled="!current" @click="openEnvCreate">新建环境</el-button>
              <el-button :icon="Refresh" @click="load">刷新</el-button>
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
                <el-button link type="primary" @click="openEnvEdit(row)">编辑</el-button>
                <el-button link :type="row.status === 'ENABLED' ? 'warning' : 'success'" @click="toggleEnv(row)">
                  {{ row.status === 'ENABLED' ? '禁用' : '启用' }}
                </el-button>
                <el-button link type="danger" @click="removeEnv(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="deptDialogVisible" :title="deptForm.id ? '编辑部门' : '新建部门'" width="520px" append-to-body>
      <el-form label-width="100px">
        <el-form-item label="部门名称">
          <el-input v-model="deptForm.deptName" />
        </el-form-item>
        <el-form-item label="部门编码" v-if="!deptForm.id">
          <el-input v-model="deptForm.deptCode" placeholder="如 RND，创建后不可修改" />
        </el-form-item>
        <el-form-item label="上级部门" v-if="!deptForm.id">
          <el-select v-model="deptForm.parentId" clearable placeholder="不选表示顶级部门" style="width: 100%">
            <el-option v-for="d in flatDepartments" :key="d.id" :label="d.deptName" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="deptForm.sort" :min="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deptDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveDept">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="envDialogVisible" :title="envForm.id ? '编辑环境' : '新建环境'" width="500px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="环境编码" v-if="!envForm.id">
          <el-input v-model="envForm.envCode" placeholder="如 uat，部门内唯一" />
        </el-form-item>
        <el-form-item label="环境名称">
          <el-input v-model="envForm.envName" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="envForm.sort" :min="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="envDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEnv">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import {
  createDept, createEnv, deleteDept, deleteEnv, deptTree, envList,
  setDeptStatus, setEnvStatus, updateDept, updateEnv
} from '../api/system'

const emit = defineEmits(['changed'])

const loading = ref(false)
const saving = ref(false)
const departments = ref([])
const current = ref(null)
const envs = ref([])

const deptDialogVisible = ref(false)
const deptForm = reactive({ id: null, deptName: '', deptCode: '', parentId: null, sort: 0 })
const envDialogVisible = ref(false)
const envForm = reactive({ id: null, envCode: '', envName: '', sort: 0 })

const flatDepartments = computed(() => {
  const result = []
  const walk = (items) => {
    for (const item of items) {
      result.push(item)
      if (item.children?.length) walk(item.children)
    }
  }
  walk(departments.value)
  return result
})

async function load() {
  loading.value = true
  try {
    departments.value = await deptTree()
    if (current.value) {
      const find = (items) => {
        for (const item of items) {
          if (item.id === current.value.id) return item
          const hit = find(item.children || [])
          if (hit) return hit
        }
        return null
      }
      current.value = find(departments.value)
    }
    if (!current.value && departments.value.length) {
      current.value = departments.value[0]
    }
    await loadEnvs()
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

function openDeptCreate() {
  Object.assign(deptForm, { id: null, deptName: '', deptCode: '', parentId: null, sort: 0 })
  deptDialogVisible.value = true
}

function openDeptEdit(row) {
  Object.assign(deptForm, {
    id: row.id,
    deptName: row.deptName,
    deptCode: row.deptCode,
    parentId: row.parentId,
    sort: row.sort || 0
  })
  deptDialogVisible.value = true
}

async function saveDept() {
  if (!deptForm.deptName || (!deptForm.id && !deptForm.deptCode)) {
    ElMessage.warning('请填写部门名称和编码')
    return
  }
  saving.value = true
  try {
    if (deptForm.id) {
      await updateDept({ id: deptForm.id, deptName: deptForm.deptName, sort: deptForm.sort })
    } else {
      await createDept({
        deptName: deptForm.deptName,
        deptCode: deptForm.deptCode,
        parentId: deptForm.parentId || null,
        sort: deptForm.sort
      })
    }
    ElMessage.success('已保存')
    deptDialogVisible.value = false
    await load()
    emit('changed')
  } finally {
    saving.value = false
  }
}

async function toggleDept(row) {
  await setDeptStatus(row.id, row.status !== 'ENABLED')
  await load()
  emit('changed')
}

async function removeDept(row) {
  await ElMessageBox.confirm(`确认删除部门「${row.deptName}」？`, '提示', { type: 'warning' })
  await deleteDept(row.id)
  if (current.value?.id === row.id) {
    current.value = null
  }
  ElMessage.success('已删除')
  await load()
  emit('changed')
}

function openEnvCreate() {
  Object.assign(envForm, { id: null, envCode: '', envName: '', sort: 0 })
  envDialogVisible.value = true
}

function openEnvEdit(row) {
  Object.assign(envForm, { id: row.id, envCode: row.envCode, envName: row.envName, sort: row.sort || 0 })
  envDialogVisible.value = true
}

async function saveEnv() {
  if (!envForm.envName || (!envForm.id && !envForm.envCode)) {
    ElMessage.warning('请填写环境编码和名称')
    return
  }
  saving.value = true
  try {
    if (envForm.id) {
      await updateEnv({ id: envForm.id, envName: envForm.envName, sort: envForm.sort })
    } else {
      await createEnv({
        departmentId: current.value.id,
        envCode: envForm.envCode,
        envName: envForm.envName,
        sort: envForm.sort
      })
    }
    ElMessage.success('已保存')
    envDialogVisible.value = false
    await loadEnvs()
    emit('changed')
  } finally {
    saving.value = false
  }
}

async function toggleEnv(row) {
  await setEnvStatus(row.id, row.status !== 'ENABLED')
  await loadEnvs()
  emit('changed')
}

async function removeEnv(row) {
  await ElMessageBox.confirm(`确认删除环境「${row.envName}」？`, '提示', { type: 'warning' })
  await deleteEnv(row.id)
  ElMessage.success('已删除')
  await loadEnvs()
  emit('changed')
}

onMounted(load)
</script>

<style scoped>
.tree-card {
  min-height: 420px;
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

.dept-actions {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #ebeef5;
  display: flex;
  align-items: center;
  gap: 6px;
}

.dept-name {
  flex: 1;
  font-weight: 600;
  font-size: 13px;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.hint {
  margin-top: 8px;
}
</style>
