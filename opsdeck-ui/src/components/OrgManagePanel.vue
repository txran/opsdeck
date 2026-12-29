<template>
  <div v-loading="loading" class="org-manage">
    <el-row :gutter="16">
      <el-col :xs="24" :md="8">
        <ContentCard title="部门">
          <template #extra>
            <el-button type="primary" size="small" @click="openDeptCreate">新建部门</el-button>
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
            <el-button
              link
              :type="current.status === 'ENABLED' ? 'warning' : 'success'"
              size="small"
              @click="toggleDept(current)"
            >
              {{ current.status === 'ENABLED' ? '禁用' : '启用' }}
            </el-button>
            <el-button
              link
              type="danger"
              size="small"
              :disabled="!current.parentId"
              @click="removeDept(current)"
            >
              删除
            </el-button>
          </div>
          <div class="hint">新建部门会自动生成 dev 环境；顶级部门不能删除或禁用。</div>
        </ContentCard>
      </el-col>
      <el-col :xs="24" :md="16">
        <ContentCard :title="`${current?.deptName || '请选择部门'} / 环境`">
          <template #extra>
            <el-button type="primary" :disabled="!current" @click="openEnvCreate">新建环境</el-button>
            <el-button :icon="Refresh" @click="load">刷新</el-button>
          </template>
          <el-table :data="envs">
            <el-table-column prop="envCode" label="编码" width="140">
              <template #default="{ row }"><span class="mono">{{ row.envCode }}</span></template>
            </el-table-column>
            <el-table-column prop="envName" label="名称" min-width="160" />
            <el-table-column prop="sort" label="排序" width="80" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <StatusTag :map="ENABLE_STATUS" :value="row.status" />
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
        </ContentCard>
      </el-col>
    </el-row>

    <FormDialog
      v-model="deptDialogVisible"
      :title="deptForm.id ? '编辑部门' : '新建部门'"
      :width="520"
      :submit="saveDept"
      :form-ref="deptFormRef"
      append-to-body
    >
      <el-form ref="deptFormRef" :model="deptForm" :rules="deptRules" label-width="100px">
        <el-form-item label="部门名称" prop="deptName">
          <el-input v-model="deptForm.deptName" />
        </el-form-item>
        <el-form-item v-if="!deptForm.id" label="部门编码" prop="deptCode">
          <el-input v-model="deptForm.deptCode" placeholder="如 RND，创建后不可修改" />
        </el-form-item>
        <el-form-item v-if="!deptForm.id" label="上级部门">
          <el-select v-model="deptForm.parentId" clearable placeholder="不选表示顶级部门" style="width: 100%">
            <el-option v-for="d in flatDepartments" :key="d.id" :label="d.deptName" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="deptForm.sort" :min="0" />
        </el-form-item>
      </el-form>
    </FormDialog>

    <FormDialog
      v-model="envDialogVisible"
      :title="envForm.id ? '编辑环境' : '新建环境'"
      :width="500"
      :submit="saveEnv"
      :form-ref="envFormRef"
      append-to-body
    >
      <el-form ref="envFormRef" :model="envForm" :rules="envRules" label-width="90px">
        <el-form-item v-if="!envForm.id" label="环境编码" prop="envCode">
          <el-input v-model="envForm.envCode" placeholder="如 uat，部门内唯一" />
        </el-form-item>
        <el-form-item label="环境名称" prop="envName">
          <el-input v-model="envForm.envName" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="envForm.sort" :min="0" />
        </el-form-item>
      </el-form>
    </FormDialog>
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
import { ENABLE_STATUS } from '../constants/status'
import ContentCard from './ContentCard.vue'
import FormDialog from './FormDialog.vue'
import StatusTag from './StatusTag.vue'

const emit = defineEmits(['changed'])

const loading = ref(false)
const departments = ref([])
const current = ref(null)
const envs = ref([])

const deptDialogVisible = ref(false)
const deptFormRef = ref()
const deptForm = reactive({ id: null, deptName: '', deptCode: '', parentId: null, sort: 0 })
const envDialogVisible = ref(false)
const envFormRef = ref()
const envForm = reactive({ id: null, envCode: '', envName: '', sort: 0 })

const deptRules = {
  deptName: [{ required: true, message: '请输入部门名称', trigger: 'blur' }],
  deptCode: [{ required: true, message: '请输入部门编码', trigger: 'blur' }]
}

const envRules = {
  envCode: [{ required: true, message: '请输入环境编码', trigger: 'blur' }],
  envName: [{ required: true, message: '请输入环境名称', trigger: 'blur' }]
}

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
  await load()
  emit('changed')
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
  await loadEnvs()
  emit('changed')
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
.dept-actions {
  display: flex;
  align-items: center;
  gap: var(--od-space-1);
  margin-top: var(--od-space-3);
  padding-top: var(--od-space-3);
  border-top: 1px solid var(--od-border-color);
}

.dept-name {
  flex: 1;
  color: var(--od-text-primary);
  font-size: 13px;
  font-weight: 600;
}

.hint {
  margin-top: var(--od-space-2);
  color: var(--od-text-secondary);
  font-size: 12px;
}
</style>
