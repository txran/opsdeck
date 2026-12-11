<template>
  <div class="deploy-task-table">
    <div class="toolbar">
      <el-select v-model="query.status" placeholder="任务状态" clearable style="width: 140px" @change="search">
        <el-option v-for="(meta, key) in DEPLOY_TASK_STATUS" :key="key" :label="meta.label" :value="key" />
      </el-select>
      <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
      <div class="grow" />
      <el-button type="primary" :icon="Upload" @click="goCreate">新建部署</el-button>
    </div>

    <el-table :data="rows" border stripe size="small">
      <el-table-column label="任务号" width="190">
        <template #default="{ row }">
          <router-link :to="`/deploy-tasks/${row.id}`" class="mono">{{ row.taskNo }}</router-link>
        </template>
      </el-table-column>
      <el-table-column label="版本" width="100">
        <template #default="{ row }"><span class="mono">{{ row.versionNo }}</span></template>
      </el-table-column>
      <el-table-column label="类型" width="90">
        <template #default="{ row }">
          <el-tag :type="row.taskType === 'ROLLBACK' ? 'warning' : 'primary'" disable-transitions>
            {{ row.taskType === 'ROLLBACK' ? '回滚' : '部署' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <StatusTag :map="DEPLOY_TASK_STATUS" :value="row.taskStatus" />
        </template>
      </el-table-column>
      <el-table-column label="进度" width="130">
        <template #default="{ row }">
          <span class="mono">{{ row.successCount }}/{{ row.totalCount }}</span>
          <span v-if="row.failCount" class="fail">（失败 {{ row.failCount }}）</span>
        </template>
      </el-table-column>
      <el-table-column prop="startTime" label="开始时间" width="170" />
      <el-table-column prop="endTime" label="结束时间" width="170">
        <template #default="{ row }">{{ row.endTime || '-' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="$router.push(`/deploy-tasks/${row.id}`)">详情</el-button>
          <el-button v-if="row.taskStatus === 'FAIL' || row.taskStatus === 'PARTIAL_FAIL'" link type="warning" @click="retry(row)">
            重试
          </el-button>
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
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Upload } from '@element-plus/icons-vue'
import StatusTag from '../../components/StatusTag.vue'
import { DEPLOY_TASK_STATUS } from '../../constants/status'
import { pageDeploys, retryDeploy } from '../../api/deploy'
import { usePolling } from '../../composables/usePolling'

const props = defineProps({
  serviceId: { type: [String, Number], required: true }
})

const router = useRouter()
const query = reactive({ pageNum: 1, pageSize: 20, status: '' })
const rows = ref([])
const total = ref(0)
const loading = ref(false)

const polling = usePolling(load, 5000, false)

async function load() {
  loading.value = true
  try {
    const data = await pageDeploys({ ...query, serviceId: props.serviceId })
    rows.value = data.list || []
    total.value = data.total || 0
    return rows.value.some((row) => row.taskStatus === 'RUNNING')
  } finally {
    loading.value = false
  }
}

async function refresh() {
  const running = await load()
  if (running) polling.start()
}

function search() {
  query.pageNum = 1
  refresh()
}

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
  query.pageNum = 1
  refresh()
})

onMounted(refresh)
</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.grow {
  flex: 1;
}

.fail {
  color: #f56c6c;
  font-size: 12px;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}
</style>