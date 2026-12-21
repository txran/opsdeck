<template>
  <div class="page" v-loading="loading">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span class="grow">操作台账</span>
          <el-switch v-model="query.all" active-text="全部部门/环境" @change="load" />
        </div>
      </template>

      <el-form :inline="true" class="filters">
        <el-form-item label="用户">
          <el-input v-model="query.username" clearable style="width: 160px" @keyup.enter="search" />
        </el-form-item>
        <el-form-item label="接口">
          <el-input v-model="query.requestUri" clearable style="width: 220px" @keyup.enter="search" />
        </el-form-item>
        <el-form-item label="结果">
          <el-select v-model="query.success" clearable style="width: 120px">
            <el-option label="成功" :value="true" />
            <el-option label="失败" :value="false" />
          </el-select>
        </el-form-item>
        <el-form-item label="时间">
          <el-date-picker
            v-model="query.range"
            type="datetimerange"
            value-format="YYYY-MM-DD HH:mm:ss"
            start-placeholder="开始"
            end-placeholder="结束"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="search">查询</el-button>
          <el-button @click="reset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="rows" border size="small" @row-click="openDetail">
        <el-table-column prop="requestTime" label="时间" width="170" />
        <el-table-column prop="username" label="用户" width="120" />
        <el-table-column label="部门/环境" min-width="160">
          <template #default="{ row }">
            {{ row.departmentName || '-' }} / {{ row.environmentName || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="requestMethod" label="方法" width="80" />
        <el-table-column prop="requestUri" label="接口" min-width="220" />
        <el-table-column prop="httpStatus" label="HTTP" width="80" />
        <el-table-column prop="businessCode" label="业务码" width="90" />
        <el-table-column prop="durationMs" label="耗时(ms)" width="100" />
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag :type="row.success ? 'success' : 'danger'" size="small">
              {{ row.success ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pager"
        background
        layout="total, prev, pager, next"
        :total="total"
        :page-size="query.pageSize"
        :current-page="query.pageNum"
        @current-change="changePage"
      />
    </el-card>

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
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { auditDetail, auditPage } from '../../api/system'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const detailVisible = ref(false)
const detail = ref({})

const query = reactive({
  username: '',
  requestUri: '',
  success: '',
  range: [],
  all: false,
  pageNum: 1,
  pageSize: 20
})

async function load() {
  loading.value = true
  try {
    const params = {
      username: query.username || undefined,
      requestUri: query.requestUri || undefined,
      success: query.success === '' ? undefined : query.success,
      startTime: query.range?.[0],
      endTime: query.range?.[1],
      all: query.all,
      pageNum: query.pageNum,
      pageSize: query.pageSize
    }
    const page = await auditPage(params)
    rows.value = page.list
    total.value = page.total
  } finally {
    loading.value = false
  }
}

function search() {
  query.pageNum = 1
  load()
}

function reset() {
  Object.assign(query, {
    username: '', requestUri: '', success: '', range: [], all: false, pageNum: 1
  })
  load()
}

function changePage(page) {
  query.pageNum = page
  load()
}

async function openDetail(row) {
  detail.value = await auditDetail(row.id)
  detailVisible.value = true
}

onMounted(load)
</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
}

.grow {
  flex: 1;
  font-weight: 600;
}

.filters {
  margin-bottom: 4px;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}

.section-title {
  margin: 16px 0 8px;
  font-weight: 600;
}

.body {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 12px;
  border-radius: 4px;
  max-height: 320px;
  overflow: auto;
  font-size: 12px;
  white-space: pre-wrap;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}
</style>