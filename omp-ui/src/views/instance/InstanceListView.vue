<template>
  <div class="page">
    <el-card>
      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="服务编码 / 服务名 / 服务器"
          clearable
          style="width: 240px"
          @keyup.enter="search"
          @clear="search"
        />
        <el-select v-model="query.status" placeholder="实例状态" clearable style="width: 150px" @change="search">
          <el-option v-for="(meta, key) in INSTANCE_STATUS" :key="key" :label="meta.label" :value="key" />
        </el-select>
        <el-select v-model="query.serviceId" placeholder="服务" clearable filterable style="width: 200px" @change="search">
          <el-option v-for="app in apps" :key="app.id" :label="`${app.serviceName}（${app.serviceCode}）`" :value="app.id" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <div class="grow" />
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
      </div>

      <InstanceTable
        :rows="rows"
        selectable
        show-service
        @changed="load"
        @selection-change="(val) => (selection = val)"
      />

      <el-pagination
        class="pagination"
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="query.pageNum"
        :page-size="query.pageSize"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="(p) => { query.pageNum = p; load() }"
        @size-change="(s) => { query.pageSize = s; query.pageNum = 1; load() }"
      />
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown } from '@element-plus/icons-vue'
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

async function load() {
  const data = await pageInstances(query)
  rows.value = data.list || []
  total.value = data.total || 0
}

function search() {
  query.pageNum = 1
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

// 实例状态由后台巡检更新，页面 10 秒拉一次
usePolling(() => load(), 10000, false)
</script>

<style scoped>
</style>
