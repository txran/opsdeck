<template>
  <div class="page">
    <el-card>
      <el-tabs v-model="activeType" @tab-change="onTabChange">
        <el-tab-pane label="运行节点" name="APP" />
        <el-tab-pane label="制品库" name="REPO" />
      </el-tabs>

      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="按名称或 IP 搜索"
          clearable
          style="width: 220px"
          @keyup.enter="search"
          @clear="search"
        />
        <el-select v-model="query.accessType" placeholder="接入方式" clearable style="width: 140px" @change="search">
          <el-option label="SSH 密码" value="SSH_PASSWORD" />
          <el-option label="SSH 密钥" value="SSH_KEY" />
          <el-option label="Agent" value="AGENT" />
        </el-select>
        <el-select v-model="query.onlineStatus" placeholder="状态" clearable style="width: 120px" @change="search">
          <el-option label="在线" value="ONLINE" />
          <el-option label="离线" value="OFFLINE" />
          <el-option label="失联" value="LOST" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <div class="grow" />
        <el-button v-if="activeType === 'APP'" type="primary" :icon="Plus" @click="openCreate('APP')">新增服务器</el-button>
        <el-button v-if="activeType === 'APP'" @click="agentVisible = true">新增 Agent</el-button>
        <el-button v-if="activeType === 'REPO'" type="primary" :disabled="repoExists" @click="openCreate('REPO')">
          新增制品库
        </el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe>
        <el-table-column label="名称" min-width="160">
          <template #default="{ row }">
            <router-link :to="`/servers/${row.id}`">{{ row.serverName }}</router-link>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <StatusTag :map="SERVER_TYPE" :value="row.serverType" />
          </template>
        </el-table-column>
        <el-table-column prop="hostIp" label="IP" min-width="130" />
        <el-table-column label="接入方式" width="110">
          <template #default="{ row }">
            <StatusTag :map="ACCESS_TYPE" :value="row.accessType" />
          </template>
        </el-table-column>
        <el-table-column prop="accessPort" label="接入端口" width="90" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <StatusTag :map="ONLINE_STATUS" :value="row.onlineStatus" />
          </template>
        </el-table-column>
        <el-table-column label="CPU" width="120">
          <template #default="{ row }">{{ percent(row.cpuUsage) }}</template>
        </el-table-column>
        <el-table-column label="内存" min-width="150">
          <template #default="{ row }">{{ usage(row.memUsage, row.memUsedMb, row.memTotalMb) }}</template>
        </el-table-column>
        <el-table-column label="磁盘" min-width="150">
          <template #default="{ row }">{{ usage(row.diskUsage, row.diskUsedMb, row.diskTotalMb) }}</template>
        </el-table-column>
        <template v-if="activeType === 'APP'">
          <el-table-column label="默认 JDK" width="100">
            <template #default="{ row }">{{ row.defaultJdkMajor ? `JDK ${row.defaultJdkMajor}` : '-' }}</template>
          </el-table-column>
          <el-table-column label="实例" width="100">
            <template #default="{ row }">{{ row.runningCount ?? 0 }} / {{ row.instanceCount ?? 0 }}</template>
          </el-table-column>
          <el-table-column label="实例安装目录" min-width="200">
            <template #default="{ row }">
              <span v-if="row.installRootConfigured" class="mono">{{ row.installRoot }}</span>
              <el-tag v-else type="warning" disable-transitions>待配置</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="服务端口池" width="130">
            <template #default="{ row }">
              <span v-if="row.servicePortStart != null && row.servicePortEnd != null" class="mono">
                {{ row.servicePortStart }} ~ {{ row.servicePortEnd }}
              </span>
              <el-tag v-else type="warning" disable-transitions>待配置</el-tag>
            </template>
          </el-table-column>
        </template>
        <template v-else>
          <el-table-column label="存放根目录" min-width="220">
            <template #default="{ row }"><span class="mono">{{ row.repoRoot || '-' }}</span></template>
          </el-table-column>
          <el-table-column label="磁盘剩余" width="130">
            <template #default="{ row }">{{ freeText(row) }}</template>
          </el-table-column>
        </template>
        <el-table-column prop="createTime" label="创建时间" width="170" />
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="confirmRemove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </el-card>

    <ServerFormDialog
      v-model="dialog.visible"
      :server="dialog.server"
      :initial-type="dialog.serverType"
      @saved="onSaved"
    />
    <AgentRegisterDialog v-model="agentVisible" @saved="load" />
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { pageServers, removeServer } from '../../api/server'
import { ACCESS_TYPE, ONLINE_STATUS, SERVER_TYPE } from '../../constants/status'
import StatusTag from '../../components/StatusTag.vue'
import ServerFormDialog from './ServerFormDialog.vue'
import AgentRegisterDialog from './AgentRegisterDialog.vue'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const activeType = ref('APP')
const repoExists = ref(false)
const agentVisible = ref(false)

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  accessType: '',
  onlineStatus: ''
})

const dialog = reactive({ visible: false, server: null, serverType: 'APP' })

async function load() {
  loading.value = true
  try {
    const params = { ...query, serverType: activeType.value }
    Object.keys(params).forEach((k) => {
      if (params[k] === '') delete params[k]
    })
    const data = await pageServers(params)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
    if (activeType.value === 'REPO') {
      repoExists.value = total.value > 0
    }
  } finally {
    loading.value = false
  }
}

async function loadRepoExists() {
  const data = await pageServers({ pageNum: 1, pageSize: 1, serverType: 'REPO' })
  repoExists.value = Number(data.total || 0) > 0
}

function search() {
  query.pageNum = 1
  load()
}

function onTabChange() {
  query.pageNum = 1
  search()
}

function openCreate(type) {
  dialog.server = null
  dialog.serverType = type
  dialog.visible = true
}

function openEdit(row) {
  dialog.server = { ...row }
  dialog.serverType = row.serverType || 'APP'
  dialog.visible = true
}

function onSaved() {
  load()
  loadRepoExists()
}

function percent(value) {
  return value == null ? '-' : `${value}%`
}

function usage(percentValue, usedMb, totalMb) {
  if (percentValue == null && usedMb == null) return '-'
  const ratio = percentValue == null ? '' : `${percentValue}%`
  const absolute = usedMb == null || totalMb == null ? '' : `（${fmtMb(usedMb)} / ${fmtMb(totalMb)}）`
  return ratio + absolute
}

function freeText(row) {
  if (row.diskTotalMb == null || row.diskUsedMb == null) return '-'
  return fmtMb(row.diskTotalMb - row.diskUsedMb)
}

function fmtMb(mb) {
  if (mb == null) return '-'
  if (mb >= 1024) return `${(mb / 1024).toFixed(1)} GB`
  return `${mb} MB`
}

function confirmRemove(row) {
  ElMessageBox.confirm(`确定删除服务器「${row.serverName}」（${row.hostIp}）吗？历史指标数据保留。`, '删除确认', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消'
  })
    .then(async () => {
      await removeServer(row.id)
      ElMessage.success('已删除')
      load()
      loadRepoExists()
    })
    .catch(() => {})
}

onMounted(async () => {
  await Promise.all([load(), loadRepoExists()])
})
</script>

<style scoped>
.page {
  padding: 16px;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.grow {
  flex: 1;
}

.mono {
  font-family: Menlo, Consolas, monospace;
  font-size: 12px;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
