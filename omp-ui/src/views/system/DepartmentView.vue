<template>
  <div class="page" v-loading="loading">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span class="grow">部门管理</span>
          <el-button type="primary" @click="openCreate">新建部门</el-button>
          <el-button :icon="Refresh" @click="load">刷新</el-button>
        </div>
      </template>

      <el-table :data="rows" row-key="id" :tree-props="{ children: 'children' }" border size="small">
        <el-table-column prop="deptName" label="部门名称" min-width="180" />
        <el-table-column prop="deptCode" label="编码" width="140" />
        <el-table-column prop="sort" label="排序" width="80" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'" size="small">
              {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="280">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link :type="row.status === 'ENABLED' ? 'warning' : 'success'" @click="toggle(row)">
              {{ row.status === 'ENABLED' ? '禁用' : '启用' }}
            </el-button>
            <el-button link type="danger" :disabled="!row.parentId" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="muted hint">新建部门会自动生成 dev 环境；顶级部门不能删除或禁用。</div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑部门' : '新建部门'" width="520px">
      <el-form label-width="100px">
        <el-form-item label="部门名称">
          <el-input v-model="form.deptName" />
        </el-form-item>
        <el-form-item label="部门编码" v-if="!form.id">
          <el-input v-model="form.deptCode" placeholder="如 RND，创建后不可修改" />
        </el-form-item>
        <el-form-item label="上级部门" v-if="!form.id">
          <el-select v-model="form.parentId" clearable placeholder="不选表示顶级部门" style="width: 100%">
            <el-option v-for="d in flatDepartments" :key="d.id" :label="d.deptName" :value="d.id" />
          </el-select>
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
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { createDept, deleteDept, deptTree, setDeptStatus, updateDept } from '../../api/system'

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const dialogVisible = ref(false)
const form = reactive({ id: null, deptName: '', deptCode: '', parentId: null, sort: 0 })

const flatDepartments = computed(() => {
  const result = []
  const walk = (items) => {
    for (const item of items) {
      result.push(item)
      if (item.children?.length) walk(item.children)
    }
  }
  walk(rows.value)
  return result
})

async function load() {
  loading.value = true
  try {
    rows.value = await deptTree()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, { id: null, deptName: '', deptCode: '', parentId: null, sort: 0 })
  dialogVisible.value = true
}

function openEdit(row) {
  Object.assign(form, { id: row.id, deptName: row.deptName, deptCode: row.deptCode, parentId: row.parentId, sort: row.sort || 0 })
  dialogVisible.value = true
}

async function save() {
  if (!form.deptName || (!form.id && !form.deptCode)) {
    ElMessage.warning('请填写部门名称和编码')
    return
  }
  saving.value = true
  try {
    if (form.id) {
      await updateDept({ id: form.id, deptName: form.deptName, sort: form.sort })
    } else {
      await createDept({
        deptName: form.deptName,
        deptCode: form.deptCode,
        parentId: form.parentId || null,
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
  await setDeptStatus(row.id, row.status !== 'ENABLED')
  await load()
}

async function remove(row) {
  await ElMessageBox.confirm(`确认删除部门「${row.deptName}」？`, '提示', { type: 'warning' })
  await deleteDept(row.id)
  ElMessage.success('已删除')
  await load()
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

.muted {
  color: #909399;
  font-size: 12px;
}

.hint {
  margin-top: 8px;
}
</style>