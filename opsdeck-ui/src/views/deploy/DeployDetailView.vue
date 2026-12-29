<template>
  <PageContainer :title="`部署任务 ${task.taskNo || ''}`" :description="`${task.serviceName || ''}${task.serviceCode ? `（${task.serviceCode}）` : ''}`" v-loading="loading">
    <template #extra>
      <el-button :icon="Back" @click="backToService">返回服务</el-button>
      <el-button
        v-if="task.taskStatus === 'FAIL' || task.taskStatus === 'PARTIAL_FAIL'"
        type="warning"
        :loading="retrying"
        @click="retry"
      >重试</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
    </template>

    <ContentCard class="summary">
      <div class="meta">
        <StatusTag :map="DEPLOY_TASK_STATUS" :value="task.taskStatus" />
        <span>版本 <b class="mono">{{ task.versionNo }}</b></span>
        <span>{{ task.taskType === 'ROLLBACK' ? '回滚' : '部署' }}</span>
        <span>成功 {{ task.successCount || 0 }} / 共 {{ task.totalCount || 0 }}</span>
      </div>
      <div class="meta">
        <span>开始：<span class="mono">{{ task.startTime || '-' }}</span></span>
        <span>结束：<span class="mono">{{ task.endTime || '-' }}</span></span>
      </div>
    </ContentCard>

    <ContentCard v-for="item in task.items || []" :key="item.id" class="item-card">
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
        <span class="mono">{{ item.startTime || '-' }} → {{ item.endTime || '-' }}</span>
        <el-button link type="primary" @click="$router.push(`/apps/${task.serviceId}?tab=deployTasks`)">查看服务</el-button>
      </div>
    </ContentCard>
  </PageContainer>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Back, Refresh } from '@element-plus/icons-vue'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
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
.summary {
  margin-bottom: var(--od-space-4);
}

.meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--od-space-5);
  color: var(--od-text-secondary);
  font-size: 13px;
}

.meta + .meta {
  margin-top: var(--od-space-2);
}

.item-card {
  margin-bottom: var(--od-space-3);
}

.item-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--od-space-2);
}

.item-title {
  color: var(--od-text-primary);
  font-size: 15px;
  font-weight: 600;
}

.item-status {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
}

.error {
  margin-bottom: var(--od-space-2);
}

.log {
  max-height: 320px;
  margin: 0;
  padding: var(--od-space-3);
  overflow: auto;
  border-radius: var(--od-radius-md);
  background: var(--od-bg-code);
  color: var(--od-text-code);
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-all;
}

.item-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: var(--od-space-2);
  color: var(--od-text-secondary);
  font-size: 12px;
}

.muted {
  color: var(--od-text-secondary);
  font-weight: 400;
  font-size: 13px;
}
</style>
