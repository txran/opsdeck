<template>
  <div class="instance-list">
    <FilterBar :model="query" :loading="loading" @search="search" @reset="reset">
      <el-form-item label="关键词">
        <el-input v-model="query.keyword" placeholder="服务编码 / 服务名 / 服务器" clearable />
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="query.status" placeholder="实例状态" clearable>
          <el-option v-for="(meta, key) in INSTANCE_STATUS" :key="key" :label="meta.label" :value="key" />
        </el-select>
      </el-form-item>
      <el-form-item label="服务">
        <el-select v-model="query.serviceId" placeholder="全部服务" clearable filterable>
          <el-option v-for="app in apps" :key="app.id" :label="`${app.serviceName}（${app.serviceCode}）`" :value="app.id" />
        </el-select>
      </el-form-item>
      <template #actions>
        <el-dropdown v-if="selection.length" @command="batch">
          <el-button type="warning">
            批量操作（{{ selection.length }}）<el-icon class="el-icon--right"><ArrowDown /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="START">启动</el-dropdown-item>
              <el-dropdown-item command="STOP">停止</el-dropdown-item>
              <el-dropdown-item command="RESTART">重启</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </template>
    </FilterBar>

    <InstanceTable
      :rows="rows"
      :loading="loading"
      selectable
      show-service
      @changed="load"
      @selection-change="(val) => (selection = val)"
    />

    <div class="list-pagination">
      <el-pagination
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="query.pageNum"
        :page-size="query.pageSize"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="(p) => { query.pageNum = p; load() }"
        @size-change="(s) => { query.pageSize = s; query.pageNum = 1; load() }"
      />
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown } from '@element-plus/icons-vue'
import FilterBar from '../../components/FilterBar.vue'
import InstanceTable from './InstanceTable.vue'
import { INSTANCE_STATUS } from '../../constants/status'
import { batchInstance, pageInstances } from '../../api/instance'
import { pageServices } from '../../api/service'
import { usePolling } from '../../composables/usePolling'

const query = reactive({ pageNum: 1, pageSize: 20, keyword: '', status: '', serviceId: null })
const rows = ref([])
const total = ref(0)
const apps = ref([])
const selection = ref([])
const loading = ref(false)

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const data = await pageInstances(query)
    rows.value = data.list || []
    total.value = data.total || 0
  } finally {
    if (!silent) loading.value = false
  }
}

function search() {
  query.pageNum = 1
  load()
}

function reset() {
  Object.assign(query, { keyword: '', status: '', serviceId: null, pageNum: 1 })
  load()
}

async function batch(action) {
  const verb = { START: '启动', STOP: '停止', RESTART: '重启' }[action]
  const ok = await ElMessageBox.confirm(`对选中的 ${selection.value.length} 个实例执行${verb}？`, `批量${verb}`, {
    type: 'warning'
  }).catch(() => false)
  if (!ok) return
  const result = await batchInstance(action, selection.value.map((row) => row.id))
  const rejected = result?.rejected || []
  if (rejected.length) {
    ElMessage.warning(`已接受 ${result?.accepted?.length || 0} 个，跳过 ${rejected.length} 个：${rejected.join('；')}`)
  } else {
    ElMessage.success(`已提交 ${result?.accepted?.length || 0} 个${verb}请求`)
  }
  load()
}

onMounted(async () => {
  const data = await pageServices({ pageNum: 1, pageSize: 200 })
  apps.value = data.list || []
  load()
})

// 实例状态由后台巡检更新，页面 10 秒静默拉一次
usePolling(() => load(true), 10000, false)
</script>

<style scoped>
.list-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--od-space-4);
}
</style>
