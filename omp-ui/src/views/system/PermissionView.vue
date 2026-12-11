<template>
  <div class="page" v-loading="loading">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span class="grow">权限管理</span>
          <span class="muted">权限树由代码定义，页面只能修改显示名称、排序和图标。</span>
          <el-button :icon="Refresh" @click="load">刷新</el-button>
        </div>
      </template>

      <el-tree
        :data="tree"
        node-key="id"
        :props="{ label: 'permName', children: 'children' }"
        default-expand-all
        :expand-on-click-node="false"
      >
        <template #default="{ data }">
          <div class="node">
            <span class="name">{{ data.permName }}</span>
            <span class="code mono">{{ data.permCode }}</span>
            <el-tag size="small" :type="typeTag(data.permType)">{{ typeLabel(data.permType) }}</el-tag>
            <el-button link type="primary" size="small" @click.stop="openEdit(data)">编辑</el-button>
          </div>
        </template>
      </el-tree>
    </el-card>

    <el-dialog v-model="dialogVisible" title="编辑权限显示" width="480px">
      <el-form label-width="100px">
        <el-form-item label="权限码">
          <el-input :model-value="form.permCode" disabled />
        </el-form-item>
        <el-form-item label="显示名称">
          <el-input v-model="form.permName" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" />
        </el-form-item>
        <el-form-item label="图标">
          <el-input v-model="form.icon" placeholder="Element Plus 图标名，如 Monitor" />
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
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { permissionTree, updatePermission } from '../../api/system'

const loading = ref(false)
const saving = ref(false)
const tree = ref([])
const dialogVisible = ref(false)
const form = reactive({ id: null, permCode: '', permName: '', sort: 0, icon: '' })

async function load() {
  loading.value = true
  try {
    tree.value = await permissionTree()
  } finally {
    loading.value = false
  }
}

function openEdit(data) {
  Object.assign(form, {
    id: data.id,
    permCode: data.permCode,
    permName: data.permName,
    sort: data.sort || 0,
    icon: data.icon || ''
  })
  dialogVisible.value = true
}

async function save() {
  if (!form.permName) {
    ElMessage.warning('显示名称不能为空')
    return
  }
  saving.value = true
  try {
    await updatePermission({
      id: form.id,
      permName: form.permName,
      sort: form.sort,
      icon: form.icon
    })
    ElMessage.success('已保存')
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

function typeLabel(type) {
  return { DIR: '目录', MENU: '菜单', BUTTON: '按钮' }[type] || type
}

function typeTag(type) {
  return { DIR: 'info', MENU: 'success', BUTTON: 'warning' }[type] || 'info'
}

onMounted(load)
</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
}

.grow {
  flex: 1;
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.node {
  display: flex;
  align-items: center;
  gap: 10px;
}

.name {
  font-weight: 500;
}

.code {
  color: #909399;
  font-size: 12px;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}
</style>