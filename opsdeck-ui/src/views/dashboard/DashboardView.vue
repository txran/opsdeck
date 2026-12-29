<template>
  <PageContainer description="服务器、服务实例与部署任务运行概览">
    <template #extra>
      <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </template>

    <div class="stat-grid">
      <StatCard label="服务器" :value="data.serverTotal || 0" tone="primary">
        <template #icon><el-icon><Monitor /></el-icon></template>
        <span class="ok">在线 {{ data.serverOnline || 0 }}</span>
        <span class="warn">失联 {{ data.serverLost || 0 }}</span>
        <span class="muted">离线 {{ data.serverOffline || 0 }}</span>
      </StatCard>
      <StatCard label="服务" :value="data.serviceTotal || 0" tone="primary">
        <template #icon><el-icon><Grid /></el-icon></template>
        <span class="muted">版本在服务详情页维护</span>
      </StatCard>
      <StatCard label="实例" :value="data.instanceTotal || 0" tone="success">
        <template #icon><el-icon><Cpu /></el-icon></template>
        <span class="ok">运行 {{ data.instanceRunning || 0 }}</span>
        <span class="muted">停止 {{ data.instanceStopped || 0 }}</span>
        <span class="danger">异常 {{ data.instanceAbnormal || 0 }}</span>
      </StatCard>
      <StatCard label="部署中任务" :value="data.deployRunning || 0" tone="warning">
        <template #icon><el-icon><Upload /></el-icon></template>
        <span class="muted">部署中的实例 {{ data.instanceDeploying || 0 }}</span>
      </StatCard>
    </div>

    <ContentCard v-if="(data.abnormalInstances || []).length" :title="`异常退出实例（${data.abnormalInstances.length}）`" class="section">
      <el-table :data="data.abnormalInstances">
        <el-table-column label="服务" min-width="160">
          <template #default="{ row }">
            <router-link :to="`/apps/${row.serviceId}`">{{ row.serviceName }}</router-link>
          </template>
        </el-table-column>
        <el-table-column label="服务器" min-width="140">
          <template #default="{ row }">{{ row.serverName }}</template>
        </el-table-column>
        <el-table-column prop="port" label="端口" width="90" class-name="od-mono-col" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <StatusTag :map="INSTANCE_STATUS" :value="row.instStatus" />
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="最后变更" width="170" class-name="od-mono-col" />
      </el-table>
    </ContentCard>

    <ContentCard title="最近部署任务" class="section">
      <el-table :data="data.recentDeploys || []">
        <el-table-column label="任务号" width="220">
          <template #default="{ row }">
            <router-link :to="`/deploy-tasks/${row.id}`" class="mono">{{ row.taskNo }}</router-link>
          </template>
        </el-table-column>
        <el-table-column label="服务" min-width="150">
          <template #default="{ row }">{{ row.serviceName }}</template>
        </el-table-column>
        <el-table-column label="版本" width="100">
          <template #default="{ row }"><span class="mono">{{ row.versionNo }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <StatusTag :map="DEPLOY_TASK_STATUS" :value="row.taskStatus" />
          </template>
        </el-table-column>
        <el-table-column label="进度" width="110">
          <template #default="{ row }">
            <span class="mono">{{ row.successCount }}/{{ row.totalCount }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="startTime" label="开始时间" width="170" class-name="od-mono-col" />
        <el-table-column prop="endTime" label="结束时间" width="170" class-name="od-mono-col">
          <template #default="{ row }">{{ row.endTime || '-' }}</template>
        </el-table-column>
      </el-table>
    </ContentCard>

    <ContentCard title="系统自检">
      <template #extra>
        <span class="mono muted">DB {{ info?.db }} · Redis {{ info?.redis }}</span>
      </template>
      <div class="muted small">
        平台版本 {{ info?.app }} {{ info?.version }} · 服务器时间 {{ info?.serverTime }} · 工作目录
        <span class="mono">{{ info?.workDir }}</span>
      </div>
    </ContentCard>
  </PageContainer>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { Cpu, Grid, Monitor, Refresh, Upload } from '@element-plus/icons-vue'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import StatCard from '../../components/StatCard.vue'
import StatusTag from '../../components/StatusTag.vue'
import { DEPLOY_TASK_STATUS, INSTANCE_STATUS } from '../../constants/status'
import { getDashboardSummary } from '../../api/dashboard'
import { ping } from '../../api/system'
import { usePolling } from '../../composables/usePolling'

const data = ref({})
const info = ref(null)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    data.value = await getDashboardSummary()
    info.value = await ping()
  } finally {
    loading.value = false
  }
}

onMounted(load)

// 看板 15 秒刷新一次，部署进度与实例状态都能跟着动
usePolling(() => load(), 15000, false)
</script>

<style scoped>
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--od-space-4);
  margin-bottom: var(--od-space-4);
}

@media (max-width: 1100px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .stat-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

.section {
  margin-bottom: var(--od-space-4);
}

.ok {
  color: var(--od-color-success);
}

.warn {
  color: var(--od-color-warning);
}

.danger {
  color: var(--od-color-danger);
}

.muted {
  color: var(--od-text-secondary);
}

.small {
  font-size: 12px;
}
</style>
