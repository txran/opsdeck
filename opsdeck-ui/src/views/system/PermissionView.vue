<template>
  <PageContainer description="权限树由代码定义，页面只能修改显示名称、排序和图标">
    <template #extra>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
    </template>

    <ContentCard v-loading="loading">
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
            <StatusTag :map="PERM_TYPE" :value="data.permType" />
            <el-button link type="primary" size="small" @click.stop="openEdit(data)">编辑</el-button>
          </div>
        </template>
      </el-tree>
    </ContentCard>

    <FormDialog v-model="dialogVisible" title="编辑权限显示" :width="480" :submit="save" :form-ref="formRef">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="权限码">
          <el-input :model-value="form.permCode" disabled />
        </el-form-item>
        <el-form-item label="显示名称" prop="permName">
          <el-input v-model="form.permName" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" />
        </el-form-item>
        <el-form-item label="图标">
          <el-input v-model="form.icon" placeholder="Element Plus 图标名，如 Monitor" />
        </el-form-item>
      </el-form>
    </FormDialog>
  </PageContainer>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { permissionTree, updatePermission } from '../../api/system'
import { PERM_TYPE } from '../../constants/status'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import FormDialog from '../../components/FormDialog.vue'
import StatusTag from '../../components/StatusTag.vue'

const loading = ref(false)
const tree = ref([])
const dialogVisible = ref(false)
const formRef = ref()
const form = reactive({ id: null, permCode: '', permName: '', sort: 0, icon: '' })

const rules = {
  permName: [{ required: true, message: '显示名称不能为空', trigger: 'blur' }]
}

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
  await updatePermission({
    id: form.id,
    permName: form.permName,
    sort: form.sort,
    icon: form.icon
  })
  ElMessage.success('已保存')
  await load()
}

onMounted(load)
</script>

<style scoped>
.node {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
}

.name {
  font-weight: 500;
}

.code {
  color: var(--od-text-secondary);
  font-size: 12px;
}
</style>
