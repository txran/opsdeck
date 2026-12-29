<template>
  <QueryTable ref="tableRef" :columns="columns" :fetch="fetchApps" :query="query" embedded :page-sizes="[10, 20, 50]">
    <template #search="{ query: searchQuery }">
      <el-form-item label="关键词">
        <el-input v-model="searchQuery.keyword" placeholder="按名称或编码搜索" clearable />
      </el-form-item>
    </template>

    <template #toolbar>
      <el-button type="primary" :icon="Plus" @click="formDialog.open()">新建服务</el-button>
    </template>

    <template #serviceName="{ row }">
      <router-link :to="`/apps/${row.id}`">{{ row.serviceName }}</router-link>
      <div class="sub mono">{{ row.serviceCode }}</div>
    </template>
    <template #instances="{ row }">
      <router-link :to="{ path: `/apps/${row.id}`, query: { tab: 'instances' } }">
        <span :class="row.runningCount > 0 ? 'ok' : 'muted'">{{ row.runningCount ?? 0 }}</span>
        <span class="muted"> / {{ row.instanceCount ?? 0 }}</span>
      </router-link>
    </template>
    <template #actions="{ row }">
      <el-button link type="primary" @click="$router.push(`/apps/${row.id}`)">详情</el-button>
      <el-button link type="primary" @click="$router.push({ path: `/apps/${row.id}/deploy` })">部署</el-button>
      <el-button link type="primary" @click="formDialog.open(row)">编辑</el-button>
      <el-button link type="danger" @click="remove(row)">删除</el-button>
    </template>
  </QueryTable>

  <AppFormDialog ref="formDialog" @saved="reload" />
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import AppFormDialog from './AppFormDialog.vue'
import QueryTable from '../../components/QueryTable.vue'
import { pageServices, removeService } from '../../api/service'

const tableRef = ref()
const formDialog = ref()
const query = reactive({ keyword: '' })

const columns = [
  { prop: 'serviceName', label: '服务', minWidth: 200 },
  { prop: 'instances', label: '实例（运行/总）', width: 130 },
  { prop: 'versionCount', label: '版本数', width: 80 },
  { prop: 'createTime', label: '创建时间', width: 175, mono: true },
  { prop: 'actions', label: '操作', width: 200, fixed: 'right', showOverflowTooltip: false }
]

async function fetchApps({ pageNum, pageSize, ...filters }) {
  return pageServices({ ...filters, pageNum, pageSize })
}

function reload() {
  tableRef.value?.reload()
}

async function remove(row) {
  const ok = await ElMessageBox.confirm(
    `删除服务「${row.serviceName}」？有实例在运行或存在部署中的任务时不允许删除。`,
    '删除确认',
    { type: 'warning' }
  ).catch(() => false)
  if (!ok) return
  await removeService(row.id)
  ElMessage.success('已删除')
  reload()
}
</script>

<style scoped>
.sub {
  color: var(--od-text-secondary);
  font-size: 12px;
}

.muted {
  color: var(--od-text-muted);
}

.ok {
  color: var(--od-color-success);
  font-weight: 600;
}
</style>
