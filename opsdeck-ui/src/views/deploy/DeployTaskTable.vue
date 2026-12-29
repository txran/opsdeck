<template>
  <QueryTable
    ref="tableRef"
    :columns="columns"
    :fetch="fetchDeploys"
    :query="query"
    embedded
    :page-sizes="[10, 20, 50]"
  >
    <template #search="{ query: searchQuery }">
      <el-form-item label="任务状态">
        <el-select v-model="searchQuery.status" placeholder="全部状态" clearable>
          <el-option v-for="(meta, key) in DEPLOY_TASK_STATUS" :key="key" :label="meta.label" :value="key" />
        </el-select>
      </el-form-item>
    </template>

    <template #toolbar="{ reload }">
      <el-button :icon="Refresh" @click="reload">刷新</el-button>
      <div class="toolbar-spacer" />
      <el-button type="primary" :icon="Upload" @click="goCreate">新建部署</el-button>
    </template>

    <template #taskNo="{ row }">
      <router-link :to="`/deploy-tasks/${row.id}`" class="mono">{{ row.taskNo }}</router-link>
    </template>
    <template #versionNo="{ row }"><span class="mono">{{ row.versionNo }}</span></template>
    <template #taskType="{ row }">
      <StatusTag :map="DEPLOY_TASK_TYPE" :value="row.taskType" />
    </template>
    <template #taskStatus="{ row }">
      <StatusTag :map="DEPLOY_TASK_STATUS" :value="row.taskStatus" />
    </template>
    <template #progress="{ row }">
      <span class="mono">{{ row.successCount }}/{{ row.totalCount }}</span>
      <span v-if="row.failCount" class="fail">（失败 {{ row.failCount }}）</span>
    </template>
    <template #endTime="{ row }">{{ row.endTime || '-' }}</template>
    <template #actions="{ row }">
      <el-button link type="primary" @click="$router.push(`/deploy-tasks/${row.id}`)">详情</el-button>
      <el-button v-if="row.taskStatus === 'FAIL' || row.taskStatus === 'PARTIAL_FAIL'" link type="warning" @click="retry(row)">
        重试
      </el-button>
    </template>
  </QueryTable>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Upload } from '@element-plus/icons-vue'
import QueryTable from '../../components/QueryTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import { DEPLOY_TASK_STATUS, DEPLOY_TASK_TYPE } from '../../constants/status'
import { pageDeploys, retryDeploy } from '../../api/deploy'
import { usePolling } from '../../composables/usePolling'

const props = defineProps({
  serviceId: { type: [String, Number], required: true }
})

const router = useRouter()
const tableRef = ref()
const query = reactive({ status: '' })
const hasRunning = ref(false)

const columns = [
  { prop: 'taskNo', label: '任务号', width: 220, mono: true },
  { prop: 'versionNo', label: '版本', width: 100 },
  { prop: 'taskType', label: '类型', width: 90, showOverflowTooltip: false },
  { prop: 'taskStatus', label: '状态', width: 110, showOverflowTooltip: false },
  { prop: 'progress', label: '进度', width: 130 },
  { prop: 'startTime', label: '开始时间', width: 170, mono: true },
  { prop: 'endTime', label: '结束时间', width: 170, mono: true },
  { prop: 'actions', label: '操作', width: 140, fixed: 'right', showOverflowTooltip: false }
]

async function fetchDeploys({ pageNum, pageSize, ...filters }) {
  const data = await pageDeploys({ ...filters, serviceId: props.serviceId, pageNum, pageSize })
  hasRunning.value = (data.list || []).some((row) => row.taskStatus === 'RUNNING')
  return data
}

const polling = usePolling(async () => {
  await tableRef.value?.reload()
  return hasRunning.value
}, 5000, false)

watch(hasRunning, (running) => {
  if (running) polling.start()
})

function goCreate() {
  router.push(`/apps/${props.serviceId}/deploy`)
}

async function retry(row) {
  const ok = await ElMessageBox.confirm(`重试任务 ${row.taskNo}？会用同样的版本和目标再跑一次。`, '重试确认', {
    type: 'warning'
  }).catch(() => false)
  if (!ok) return
  const taskId = await retryDeploy(row.id)
  ElMessage.success('已创建重试任务')
  router.push(`/deploy-tasks/${taskId}`)
}

watch(() => props.serviceId, () => {
  tableRef.value?.search()
})
</script>

<style scoped>
.toolbar-spacer {
  flex: 1;
}

.fail {
  color: var(--od-color-danger);
  font-size: 12px;
}
</style>
