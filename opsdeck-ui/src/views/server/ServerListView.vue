<template>
  <PageContainer description="管理运行节点与制品库">
    <QueryTable ref="tableRef" :columns="columns" :fetch="fetchServers" :query="query" row-key="id">
      <template #header>
        <el-tabs v-model="activeType" @tab-change="onTabChange">
          <el-tab-pane label="运行节点" name="APP" />
          <el-tab-pane label="制品库" name="REPO" />
        </el-tabs>
      </template>

      <template #search="{ query: searchQuery }">
        <el-form-item label="关键词">
          <el-input v-model="searchQuery.keyword" placeholder="按名称或 IP 搜索" clearable />
        </el-form-item>
        <el-form-item label="接入方式">
          <el-select v-model="searchQuery.accessType" placeholder="全部" clearable>
            <el-option label="SSH 密码" value="SSH_PASSWORD" />
            <el-option label="SSH 密钥" value="SSH_KEY" />
            <el-option label="Agent" value="AGENT" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="searchQuery.onlineStatus" placeholder="全部" clearable>
            <el-option label="在线" value="ONLINE" />
            <el-option label="离线" value="OFFLINE" />
            <el-option label="失联" value="LOST" />
          </el-select>
        </el-form-item>
      </template>

      <template #toolbar>
        <el-button v-if="activeType === 'APP'" type="primary" :icon="Plus" @click="openCreate('APP')">
          新增服务器
        </el-button>
        <el-button v-if="activeType === 'APP'" @click="agentVisible = true">新增 Agent</el-button>
        <el-button v-if="activeType === 'REPO'" type="primary" :disabled="repoExists" @click="openCreate('REPO')">
          新增制品库
        </el-button>
      </template>

      <template #serverName="{ row }">
        <router-link :to="`/servers/${row.id}`">{{ row.serverName }}</router-link>
      </template>
      <template #serverType="{ row }">
        <StatusTag :map="SERVER_TYPE" :value="row.serverType" />
      </template>
      <template #accessType="{ row }">
        <StatusTag :map="ACCESS_TYPE" :value="row.accessType" />
      </template>
      <template #onlineStatus="{ row }">
        <StatusTag :map="ONLINE_STATUS" :value="row.onlineStatus" />
      </template>
      <template #cpuUsage="{ row }">{{ percent(row.cpuUsage) }}</template>
      <template #memUsage="{ row }">{{ usage(row.memUsage, row.memUsedMb, row.memTotalMb) }}</template>
      <template #diskUsage="{ row }">{{ usage(row.diskUsage, row.diskUsedMb, row.diskTotalMb) }}</template>
      <template #defaultJdkMajor="{ row }">
        {{ row.defaultJdkMajor ? `JDK ${row.defaultJdkMajor}` : '-' }}
      </template>
      <template #instances="{ row }">{{ row.runningCount ?? 0 }} / {{ row.instanceCount ?? 0 }}</template>
      <template #installRoot="{ row }">
        <span v-if="row.installRootConfigured" class="mono">{{ row.installRoot }}</span>
        <el-tag v-else type="warning" disable-transitions>待配置</el-tag>
      </template>
      <template #portPool="{ row }">
        <span v-if="row.servicePortStart != null && row.servicePortEnd != null" class="mono">
          {{ row.servicePortStart }} ~ {{ row.servicePortEnd }}
        </span>
        <el-tag v-else type="warning" disable-transitions>待配置</el-tag>
      </template>
      <template #repoRoot="{ row }">
        <span class="mono">{{ row.repoRoot || '-' }}</span>
      </template>
      <template #diskFree="{ row }">{{ freeText(row) }}</template>
      <template #actions="{ row }">
        <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
        <el-button link type="danger" @click="confirmRemove(row)">删除</el-button>
      </template>
    </QueryTable>

    <ServerFormDialog
      v-model="dialog.visible"
      :server="dialog.server"
      :initial-type="dialog.serverType"
      @saved="onSaved"
    />
    <AgentRegisterDialog v-model="agentVisible" @saved="onSaved" />
  </PageContainer>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { pageServers, removeServer } from '../../api/server'
import { ACCESS_TYPE, ONLINE_STATUS, SERVER_TYPE } from '../../constants/status'
import PageContainer from '../../components/PageContainer.vue'
import QueryTable from '../../components/QueryTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import ServerFormDialog from './ServerFormDialog.vue'
import AgentRegisterDialog from './AgentRegisterDialog.vue'

const tableRef = ref()
const activeType = ref('APP')
const repoExists = ref(false)
const agentVisible = ref(false)

const query = reactive({
  keyword: '',
  accessType: '',
  onlineStatus: ''
})

const dialog = reactive({ visible: false, server: null, serverType: 'APP' })

const columns = computed(() => {
  const base = [
    { prop: 'serverName', label: '名称', minWidth: 160 },
    { prop: 'serverType', label: '类型', width: 100 },
    { prop: 'hostIp', label: 'IP', minWidth: 130 },
    { prop: 'accessType', label: '接入方式', width: 110 },
    { prop: 'accessPort', label: '接入端口', width: 90 },
    { prop: 'onlineStatus', label: '状态', width: 90 },
    { prop: 'cpuUsage', label: 'CPU', width: 120 },
    { prop: 'memUsage', label: '内存', minWidth: 150 },
    { prop: 'diskUsage', label: '磁盘', minWidth: 150 }
  ]
  if (activeType.value === 'APP') {
    base.push(
      { prop: 'defaultJdkMajor', label: '默认 JDK', width: 100 },
      { prop: 'instances', label: '实例', width: 100 },
      { prop: 'installRoot', label: '实例安装目录', minWidth: 200 },
      { prop: 'portPool', label: '服务端口池', width: 130 }
    )
  } else {
    base.push(
      { prop: 'repoRoot', label: '存放根目录', minWidth: 220 },
      { prop: 'diskFree', label: '磁盘剩余', width: 130 }
    )
  }
  base.push(
    { prop: 'createTime', label: '创建时间', width: 170 },
    { prop: 'actions', label: '操作', width: 150, fixed: 'right' }
  )
  return base
})

async function fetchServers({ pageNum, pageSize, ...filters }) {
  const data = await pageServers({ pageNum, pageSize, serverType: activeType.value, ...filters })
  if (activeType.value === 'REPO') {
    repoExists.value = Number(data.total || 0) > 0
  }
  return data
}

async function loadRepoExists() {
  const data = await pageServers({ pageNum: 1, pageSize: 1, serverType: 'REPO' })
  repoExists.value = Number(data.total || 0) > 0
}

function onTabChange() {
  tableRef.value?.search()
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
  tableRef.value?.reload()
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
      tableRef.value?.reload()
      loadRepoExists()
    })
    .catch(() => {})
}

onMounted(async () => {
  await loadRepoExists()
})
</script>
