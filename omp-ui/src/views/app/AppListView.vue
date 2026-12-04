<template>
  <div class="page">
    <el-card>
      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="按名称或编码搜索"
          clearable
          style="width: 220px"
          @keyup.enter="search"
          @clear="search"
        />
        <el-input
          v-model="query.groupName"
          placeholder="分组"
          clearable
          style="width: 140px"
          @keyup.enter="search"
          @clear="search"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <div class="grow" />
        <el-button type="primary" :icon="Plus" @click="formDialog.open()">新建服务</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe>
        <el-table-column label="服务" min-width="200">
          <template #default="{ row }">
            <router-link :to="`/apps/${row.id}`">{{ row.appName }}</router-link>
            <div class="sub mono">{{ row.appCode }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="groupName" label="分组" width="100">
          <template #default="{ row }">{{ row.groupName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="defaultPort" label="默认端口" width="90" />
        <el-table-column label="实例（运行/总）" width="130">
          <template #default="{ row }">
            <!-- 点数字直接进该服务的实例列表，不用先进详情再找 tab -->
            <router-link :to="{ path: `/apps/${row.id}`, query: { tab: 'instances' } }">
              <span :class="row.runningCount > 0 ? 'ok' : 'muted'">{{ row.runningCount ?? 0 }}</span>
              <span class="muted"> / {{ row.instanceCount ?? 0 }}</span>
            </router-link>
          </template>
        </el-table-column>
        <el-table-column label="版本数" width="80">
          <template #default="{ row }">{{ row.versionCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '-' }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="160" class-name="nowrap-col" />
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="$router.push(`/apps/${row.id}`)">详情</el-button>
            <el-button link type="primary" @click="$router.push({ path: '/deploy-tasks', query: { appId: row.id, create: '1' } })">部署</el-button>
            <el-button link type="primary" @click="formDialog.open(row)">编辑</el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pagination"
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="query.pageNum"
        :page-size="query.pageSize"
        :page-sizes="[10, 20, 50]"
        @current-change="(p) => { query.pageNum = p; load() }"
        @size-change="(s) => { query.pageSize = s; query.pageNum = 1; load() }"
      />
    </el-card>

    <AppFormDialog ref="formDialog" @saved="load" />
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import AppFormDialog from './AppFormDialog.vue'
import { pageServices, removeService } from '../../api/service'

const query = reactive({ pageNum: 1, pageSize: 20, keyword: '', groupName: '' })
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const formDialog = ref()

async function load() {
  loading.value = true
  try {
    const data = await pageServices(query)
    rows.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

function search() {
  query.pageNum = 1
  load()
}

async function remove(row) {
  const ok = await ElMessageBox.confirm(
    `删除服务「${row.appName}」？有实例在运行或存在部署中的任务时不允许删除。`,
    '删除确认',
    { type: 'warning' }
  ).catch(() => false)
  if (!ok) return
  await removeService(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.sub {
  color: #909399;
  font-size: 12px;
}

.muted {
  color: #c0c4cc;
}

.ok {
  color: #67c23a;
  font-weight: 600;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}
</style>
