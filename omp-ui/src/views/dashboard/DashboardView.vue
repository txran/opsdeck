<template>
  <div class="page">
    <el-row :gutter="12" class="kpi-row">
      <el-col :span="6">
        <el-card class="kpi">
          <div class="kpi-label">服务器</div>
          <div class="kpi-value">{{ data.serverTotal || 0 }}</div>
          <div class="kpi-sub">
            <span class="ok">在线 {{ data.serverOnline || 0 }}</span>
            <span class="warn">失联 {{ data.serverLost || 0 }}</span>
            <span class="muted">离线 {{ data.serverOffline || 0 }}</span>
          </div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card class="kpi">
          <div class="kpi-label">服务</div>
          <div class="kpi-value">{{ data.serviceTotal || 0 }}</div>
          <div class="kpi-sub">
            <span class="muted">版本在服务详情页维护</span>
          </div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card class="kpi">
          <div class="kpi-label">实例</div>
          <div class="kpi-value">{{ data.instanceTotal || 0 }}</div>
          <div class="kpi-sub">
            <span class="ok">运行 {{ data.instanceRunning || 0 }}</span>
            <span class="muted">停止 {{ data.instanceStopped || 0 }}</span>
            <span class="danger">异常 {{ data.instanceAbnormal || 0 }}</span>
          </div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card class="kpi">
          <div class="kpi-label">部署中任务</div>
          <div class="kpi-value">{{ data.deployRunning || 0 }}</div>
          <div class="kpi-sub">
            <span class="muted">部署中的实例 {{ data.instanceDeploying || 0 }}</span>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-card v-if="(data.abnormalInstances || []).length" class="section">
      <template #header>
        <div class="toolbar">
          <span class="grow danger">异常退出实例（{{ data.abnormalInstances.length }}）</span>
        </div>
      </template>
      <el-table :data="data.abnormalInstances" border size="small">
        <el-table-column label="服务" min-width="160">
          <template #default="{ row }">
            <router-link :to="`/apps/${row.serviceId}`">{{ row.serviceName }}</router-link>
          </template>
        </el-table-column>
        <el-table-column label="服务器" min-width="140">
          <template #default="{ row }">{{ row.serverName }}</template>
        </el-table-column>
        <el-table-column prop="port" label="端口" width="90" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <StatusTag :map="INSTANCE_STATUS" :value="row.instStatus" />
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="最后变更" width="170" />
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="toolbar">
          <span class="grow">最近部署任务</span>
          <el-button link type="primary" @click="$router.push('/deploy-tasks')">全部任务</el-button>
          <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        </div>
      </template>
      <el-table :data="data.recentDeploys || []" border size="small">
        <el-table-column label="任务号" width="190">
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
        <el-table-column prop="startTime" label="开始时间" width="170" />
        <el-table-column prop="endTime" label="结束时间" width="170">
          <template #default="{ row }">{{ row.endTime || '-' }}</template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="section">
      <template #header>
        <div class="toolbar">
          <span class="grow">系统自检</span>
          <span class="mono muted">DB {{ info?.db }} · Redis {{ info?.redis }}</span>
        </div>
      </template>
      <div class="muted small">
        平台版本 {{ info?.app }} {{ info?.version }} · 服务器时间 {{ info?.serverTime }} · 工作目录
        <span class="mono">{{ info?.workDir }}</span>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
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
.kpi-row {
  margin-bottom: 12px;
}

.kpi {
  height: 100%;
}

.kpi-label {
  color: #909399;
  font-size: 13px;
}

.kpi-value {
  font-size: 28px;
  font-weight: 600;
  line-height: 1.4;
}

.kpi-sub {
  display: flex;
  gap: 12px;
  font-size: 12px;
}

.ok {
  color: #67c23a;
}

.warn {
  color: #e6a23c;
}

.danger {
  color: #f56c6c;
}

.muted {
  color: #909399;
}

.section {
  margin-bottom: 12px;
}

.small {
  font-size: 12px;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}
</style>
