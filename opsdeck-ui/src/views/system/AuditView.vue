<template>
  <PageContainer description="记录平台操作与接口调用，点击行查看台账详情">
    <QueryTable ref="tableRef" :columns="columns" :fetch="fetchAudit" :query="query" row-key="id" @row-click="openDetail">
      <template #search="{ query: searchQuery }">
        <el-form-item label="用户">
          <el-input v-model="searchQuery.username" clearable />
        </el-form-item>
        <el-form-item label="接口">
          <el-input v-model="searchQuery.requestUri" clearable />
        </el-form-item>
        <el-form-item label="结果">
          <el-select v-model="searchQuery.success" clearable>
            <el-option label="成功" :value="true" />
            <el-option label="失败" :value="false" />
          </el-select>
        </el-form-item>
        <el-form-item label="时间">
          <el-date-picker
            v-model="searchQuery.range"
            type="datetimerange"
            value-format="YYYY-MM-DD HH:mm:ss"
            start-placeholder="开始"
            end-placeholder="结束"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="范围">
          <el-switch v-model="searchQuery.all" active-text="全部部门/环境" />
        </el-form-item>
      </template>

      <template #departmentName="{ row }">
        {{ row.departmentName || '-' }} / {{ row.environmentName || '-' }}
      </template>
      <template #success="{ row }">
        <StatusTag :map="AUDIT_RESULT" :value="String(row.success)" />
      </template>
    </QueryTable>

    <el-drawer v-model="detailVisible" title="台账详情" size="560px">
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="时间">{{ detail.requestTime }}</el-descriptions-item>
        <el-descriptions-item label="用户">{{ detail.username || '-' }}</el-descriptions-item>
        <el-descriptions-item label="部门/环境">
          {{ detail.departmentName || '-' }} / {{ detail.environmentName || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="接口">{{ detail.requestMethod }} {{ detail.requestUri }}</el-descriptions-item>
        <el-descriptions-item label="查询串">{{ detail.queryString || '-' }}</el-descriptions-item>
        <el-descriptions-item label="HTTP / 业务码">
          {{ detail.httpStatus }} / {{ detail.businessCode ?? '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="耗时">{{ detail.durationMs }} ms</el-descriptions-item>
        <el-descriptions-item label="IP">{{ detail.clientIp || '-' }}</el-descriptions-item>
        <el-descriptions-item label="错误">{{ detail.errorMsg || '-' }}</el-descriptions-item>
      </el-descriptions>
      <div class="section-title">请求体</div>
      <pre class="body mono">{{ detail.requestBody || '无' }}</pre>
    </el-drawer>
  </PageContainer>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { auditDetail, auditPage } from '../../api/system'
import { AUDIT_RESULT } from '../../constants/status'
import PageContainer from '../../components/PageContainer.vue'
import QueryTable from '../../components/QueryTable.vue'
import StatusTag from '../../components/StatusTag.vue'

const tableRef = ref()
const detailVisible = ref(false)
const detail = ref({})

const query = reactive({
  username: '',
  requestUri: '',
  success: '',
  range: [],
  all: false
})

const columns = [
  { prop: 'requestTime', label: '时间', width: 180, mono: true },
  { prop: 'username', label: '用户', width: 120 },
  { prop: 'departmentName', label: '部门/环境', minWidth: 160 },
  { prop: 'requestMethod', label: '方法', width: 80, mono: true },
  { prop: 'requestUri', label: '接口', minWidth: 220, mono: true },
  { prop: 'httpStatus', label: 'HTTP', width: 80, mono: true },
  { prop: 'businessCode', label: '业务码', width: 90, mono: true },
  { prop: 'durationMs', label: '耗时(ms)', width: 100, mono: true },
  { prop: 'success', label: '结果', width: 90, showOverflowTooltip: false }
]

async function fetchAudit({ pageNum, pageSize, range, ...filters }) {
  return auditPage({
    ...filters,
    startTime: range?.[0],
    endTime: range?.[1],
    pageNum,
    pageSize
  })
}

async function openDetail(row) {
  detail.value = await auditDetail(row.id)
  detailVisible.value = true
}
</script>

<style scoped>
.section-title {
  margin: var(--od-space-4) 0 var(--od-space-2);
  color: var(--od-text-primary);
  font-weight: 600;
}

.body {
  max-height: 320px;
  padding: var(--od-space-3);
  overflow: auto;
  border-radius: var(--od-radius-md);
  background: var(--od-bg-code);
  color: var(--od-text-code);
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
