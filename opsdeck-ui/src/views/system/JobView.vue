<template>
  <PageContainer description="管理系统定时任务的启停与执行频率，变更即时生效">
    <template #extra>
      <el-button @click="reload">刷新</el-button>
    </template>

    <QueryTable
      ref="tableRef"
      :columns="columns"
      :fetch="fetchJobs"
      :query="query"
      row-key="id"
      :paginated="false"
    >
      <template #jobName="{ row }">
        <div class="job-name">{{ row.jobName }}</div>
        <div v-if="row.description" class="job-desc">{{ row.description }}</div>
      </template>
      <template #jobGroup="{ row }">
        <StatusTag :map="JOB_GROUP" :value="row.jobGroup" />
      </template>
      <template #scheduleType="{ row }">
        <StatusTag :map="SCHEDULE_TYPE" :value="row.scheduleType" />
      </template>
      <template #scheduleExpr="{ row }">
        <span v-if="row.scheduleType === 'INTERVAL'">每 {{ row.scheduleExpr }} 秒</span>
        <span v-else class="mono">{{ row.scheduleExpr }}</span>
      </template>
      <template #nextFireTime="{ row }">
        <span v-if="row.enabled">{{ row.nextFireTime || '-' }}</span>
        <span v-else>已停用</span>
      </template>
      <template #enabled="{ row }">
        <el-switch
          :model-value="row.enabled"
          :loading="togglingId === row.id"
          :disabled="togglingId === row.id"
          @change="(value) => toggle(row, value)"
        />
      </template>
      <template #actions="{ row }">
        <el-button link type="primary" @click="openEdit(row)">编辑频率</el-button>
      </template>
    </QueryTable>

    <JobScheduleDialog v-model="dialogVisible" :job="editingJob" @submitted="reload" />
  </PageContainer>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { jobList, setJobEnabled } from '../../api/system'
import { JOB_GROUP, SCHEDULE_TYPE } from '../../constants/status'
import PageContainer from '../../components/PageContainer.vue'
import QueryTable from '../../components/QueryTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import JobScheduleDialog from './JobScheduleDialog.vue'

/** 停用后不会自动刷新状态的任务，切换前需二次确认 */
const CORE_JOBS = ['server-probe', 'instance-status']

const tableRef = ref()
const query = reactive({})
const togglingId = ref(null)
const dialogVisible = ref(false)
const editingJob = ref(null)

const columns = [
  { prop: 'jobName', label: '任务', minWidth: 280, showOverflowTooltip: false },
  { prop: 'jobGroup', label: '分组', width: 90, showOverflowTooltip: false },
  { prop: 'scheduleType', label: '类型', width: 100, showOverflowTooltip: false },
  { prop: 'scheduleExpr', label: '频率', minWidth: 160 },
  { prop: 'nextFireTime', label: '下次执行时间', width: 180, mono: true },
  { prop: 'enabled', label: '启停', width: 80, showOverflowTooltip: false },
  { prop: 'actions', label: '操作', width: 110, fixed: 'right', showOverflowTooltip: false }
]

async function fetchJobs() {
  const rows = (await jobList()) || []
  return { list: rows, total: rows.length }
}

function reload() {
  return tableRef.value?.reload()
}

async function toggle(row, enabled) {
  if (!enabled && CORE_JOBS.includes(row.jobKey)) {
    try {
      await ElMessageBox.confirm(
        '停用后服务器在线状态或实例异常退出将不再自动更新，确认停用？',
        '停用定时任务',
        { type: 'warning' }
      )
    } catch {
      return
    }
  }
  togglingId.value = row.id
  try {
    await setJobEnabled({ id: row.id, enabled })
    ElMessage.success(enabled ? '已启用' : '已停用')
    await reload()
  } catch {
    // 错误提示由请求拦截器统一弹出，开关保持原状态
  } finally {
    togglingId.value = null
  }
}

function openEdit(row) {
  editingJob.value = row
  dialogVisible.value = true
}
</script>

<style scoped>
.job-name {
  color: var(--od-text-primary);
  font-weight: 500;
}

.job-desc {
  margin-top: var(--od-space-1);
  color: var(--od-text-secondary);
  font-size: 12px;
  line-height: 18px;
}
</style>
