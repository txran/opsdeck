<template>
  <div class="page" v-loading="loading">
    <el-card class="head-card">
      <div class="head">
        <div>
          <div class="title">
            部署任务 <span class="mono">{{ task.taskNo }}</span>
            <StatusTag :map="DEPLOY_TASK_STATUS" :value="task.taskStatus" />
          </div>
          <div class="meta">
            <span>{{ task.serviceName }}（{{ task.serviceCode }}）</span>
            <span>版本 <b class="mono">{{ task.versionNo }}</b></span>
            <span>{{ task.taskType === 'ROLLBACK' ? '回滚' : '部署' }}</span>
            <span>成功 {{ task.successCount || 0 }} / 共 {{ task.totalCount || 0 }}</span>
          </div>
          <div class="meta">
            <span>开始：{{ task.startTime || '-' }}</span>
            <span>结束：{{ task.endTime || '-' }}</span>
          </div>
        </div>
        <div class="actions">
          <el-button :icon="Back" @click="backToService">返回服务</el-button>
          <el-button
            v-if="task.taskStatus === 'FAIL' || task.taskStatus === 'PARTIAL_FAIL'"
            type="warning"
            :loading="retrying"
            @click="retry"
          >重试</el-button>
          <el-button :icon="Refresh" @click="load">刷新</el-button>
        </div>
      </div>
    </el-card>

    <el-card v-for="item in task.items || []" :key="item.id" class="item-card">
      <div class="item-head">
        <div class="item-title">
          {{ item.serverName }}
          <span class="mono muted">{{ item.hostIp }}</span>
          <span class="mono">:{{ item.port }}</span>
        </div>
        <div class="item-status">
          <el-tag size="small" type="info" disable-transitions>当前步骤 {{ stepLabel(item.currentStep) }}</el-tag>
          <StatusTag :map="DEPLOY_ITEM_STATUS" :value="item.itemStatus" />
        </div>
      </div>

      <el-alert v-if="item.errorMsg" type="error" :closable="false" show-icon class="error" :title="item.errorMsg" />

      <pre class="log mono">{{ item.stepLog || '等待执行…' }}</pre>

      <div class="item-foot">
        <span>{{ item.startTime || '-' }} → {{ item.endTime || '-' }}</span>
        <el-button link type="primary" @click="$router.push(`/apps/${task.serviceId}?tab=deployTasks`)">查看服务</el-button>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Back, Refresh } from '@element-plus/icons-vue'
import StatusTag from '../../components/StatusTag.vue'
import { DEPLOY_ITEM_STATUS, DEPLOY_TASK_STATUS } from '../../constants/status'
import { getDeploy, retryDeploy } from '../../api/deploy'
import { usePolling } from '../../composables/usePolling'

const route = useRoute()
const router = useRouter()
const taskId = route.params.id

const task = ref({})
const loading = ref(false)
const retrying = ref(false)

const STEP_LABEL = {
  STOP_OLD: '停旧实例',
  BACKUP: '备份',
  TRANSFER: '传输 jar',
  SCRIPT: '生成脚本',
  START: '启动',
  CONFIRM: '确认存活',
  RECOVER: '回滚恢复',
  DONE: '完成'
}

function stepLabel(step) {
  return STEP_LABEL[step] || step || '-'
}

const finished = computed(() =>
  ['SUCCESS', 'FAIL', 'PARTIAL_FAIL', 'INTERRUPTED'].includes(task.value.taskStatus)
)

async function load() {
  loading.value = !task.value.id
  try {
    task.value = await getDeploy(taskId)
  } finally {
    loading.value = false
  }
}

function backToService() {
  if (task.value.serviceId) {
    router.push(`/apps/${task.value.serviceId}?tab=deployTasks`)
  } else {
    router.push('/apps')
  }
}

async function retry() {
  retrying.value = true
  try {
    const newTaskId = await retryDeploy(taskId)
    ElMessage.success('已创建重试任务')
    router.push(`/deploy-tasks/${newTaskId}`)
  } finally {
    retrying.value = false
  }
}

onMounted(load)

// 进行中的任务每 3 秒刷新，结束时自动停止
usePolling(async () => {
  await load()
  return !finished.value
}, 3000, false)
</script>

<style scoped>
.head-card {
  margin-bottom: 12px;
}

.head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
}

.title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 18px;
  font-weight: 600;
}

.meta {
  display: flex;
  gap: 20px;
  margin-top: 6px;
  color: #606266;
  font-size: 13px;
}

.item-card {
  margin-bottom: 12px;
}

.item-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.item-title {
  font-size: 15px;
  font-weight: 600;
}

.item-status {
  display: flex;
  gap: 8px;
  align-items: center;
}

.error {
  margin-bottom: 8px;
}

.log {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 12px;
  border-radius: 4px;
  max-height: 320px;
  overflow: auto;
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
  margin: 0;
}

.item-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 8px;
  color: #909399;
  font-size: 12px;
}

.muted {
  color: #909399;
  font-weight: 400;
  font-size: 13px;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}
</style>
