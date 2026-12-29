<template>
  <PageContainer description="管理运行节点与制品库">
    <ContentCard>
      <div class="list-head">
        <el-tabs v-model="activeType" class="type-tabs" @tab-change="onTabChange">
          <el-tab-pane label="运行节点" name="APP" />
          <el-tab-pane label="制品库" name="REPO" />
        </el-tabs>
        <el-radio-group v-model="viewMode" class="view-toggle" @change="onViewChange">
          <el-radio-button value="list">
            <el-icon><List /></el-icon>
            <span>列表</span>
          </el-radio-button>
          <el-radio-button value="card">
            <el-icon><Grid /></el-icon>
            <span>卡片</span>
          </el-radio-button>
        </el-radio-group>
      </div>

      <FilterBar :model="query" :loading="viewMode === 'card' && cardsLoading" @search="onSearch" @reset="onReset">
        <el-form-item label="关键词">
          <el-input v-model="query.keyword" placeholder="按名称或 IP 搜索" clearable />
        </el-form-item>
        <el-form-item label="接入方式">
          <el-select v-model="query.accessType" placeholder="全部" clearable>
            <el-option label="SSH 密码" value="SSH_PASSWORD" />
            <el-option label="SSH 密钥" value="SSH_KEY" />
            <el-option label="Agent" value="AGENT" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.onlineStatus" placeholder="全部" clearable>
            <el-option label="在线" value="ONLINE" />
            <el-option label="离线" value="OFFLINE" />
            <el-option label="失联" value="LOST" />
          </el-select>
        </el-form-item>
      </FilterBar>

      <div class="toolbar-row">
        <el-button v-if="activeType === 'APP'" type="primary" :icon="Plus" @click="openCreate('APP')">
          新增服务器
        </el-button>
        <el-button v-if="activeType === 'REPO'" type="primary" :disabled="repoExists" @click="openCreate('REPO')">
          新增制品库
        </el-button>
      </div>

      <QueryTable
        v-if="viewMode === 'list'"
        ref="tableRef"
        embedded
        :columns="columns"
        :fetch="fetchServers"
        :query="query"
        row-key="id"
      >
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
        <template #resource="{ row }">
          <div class="resource-cell">
            <div class="resource-percent">
              CPU {{ percent(row.cpuUsage) }} · 内存 {{ percent(row.memUsage) }} · 磁盘 {{ percent(row.diskUsage) }}
            </div>
            <div class="resource-detail">
              内存 {{ compactUsage(row.memUsedMb, row.memTotalMb) }} · 磁盘 {{ compactUsage(row.diskUsedMb, row.diskTotalMb) }}
            </div>
          </div>
        </template>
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

      <template v-else>
        <div v-loading="cardsLoading" class="cards-area">
          <div v-if="cards.length" class="card-grid">
            <ServerCard
              v-for="row in cards"
              :key="row.id"
              :server="row"
              @edit="openEdit"
              @remove="confirmRemove"
            />
          </div>
          <el-empty v-else-if="!cardsLoading" description="暂无服务器" :image-size="80" />
        </div>
        <div v-if="cardTotal > 0" class="card-pagination">
          <el-pagination
            :current-page="cardPageNum"
            :page-size="cardPageSize"
            :total="cardTotal"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next, jumper"
            @current-change="onCardPageChange"
            @size-change="onCardSizeChange"
          />
        </div>
      </template>
    </ContentCard>

    <ServerFormDialog
      v-model="dialog.visible"
      :server="dialog.server"
      :initial-type="dialog.serverType"
      @saved="onSaved"
    />
  </PageContainer>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Grid, List, Plus } from '@element-plus/icons-vue'
import { pageServers, removeServer } from '../../api/server'
import { ACCESS_TYPE, ONLINE_STATUS, SERVER_TYPE } from '../../constants/status'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import FilterBar from '../../components/FilterBar.vue'
import QueryTable from '../../components/QueryTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import ServerCard from './ServerCard.vue'
import ServerFormDialog from './ServerFormDialog.vue'

const VIEW_STORAGE_KEY = 'opsdeck-server-view'
const INITIAL_QUERY = { keyword: '', accessType: '', onlineStatus: '' }

const tableRef = ref()
const activeType = ref('APP')
const repoExists = ref(false)
const viewMode = ref(readViewMode())

const query = reactive({ ...INITIAL_QUERY })

const dialog = reactive({ visible: false, server: null, serverType: 'APP' })

// 卡片视图的分页与数据（列表视图由 QueryTable 内部维护）
const cards = ref([])
const cardTotal = ref(0)
const cardPageNum = ref(1)
const cardPageSize = ref(20)
const cardsLoading = ref(false)
let cardRequestSeq = 0

const columns = computed(() => {
  const base = [
    { prop: 'serverName', label: '名称', minWidth: 150 },
    { prop: 'serverType', label: '类型', width: 100, showOverflowTooltip: false },
    { prop: 'hostIp', label: 'IP', width: 130, mono: true },
    { prop: 'accessType', label: '接入方式', width: 100, showOverflowTooltip: false },
    { prop: 'accessPort', label: '接入端口', width: 80, mono: true },
    { prop: 'onlineStatus', label: '状态', width: 80, showOverflowTooltip: false },
    { prop: 'resource', label: '资源', minWidth: 240 }
  ]
  if (activeType.value === 'APP') {
    base.push(
      { prop: 'defaultJdkMajor', label: '默认 JDK', width: 85 },
      { prop: 'instances', label: '实例', width: 80 },
      { prop: 'installRoot', label: '实例安装目录', minWidth: 170, mono: true },
      { prop: 'portPool', label: '服务端口池', width: 120, mono: true }
    )
  } else {
    base.push(
      { prop: 'repoRoot', label: '存放根目录', minWidth: 200, mono: true },
      { prop: 'diskFree', label: '磁盘剩余', width: 110 }
    )
  }
  base.push(
    { prop: 'createTime', label: '创建时间', width: 175, mono: true },
    { prop: 'actions', label: '操作', width: 120, fixed: 'right' }
  )
  return base
})

function readViewMode() {
  try {
    return localStorage.getItem(VIEW_STORAGE_KEY) === 'card' ? 'card' : 'list'
  } catch {
    return 'list'
  }
}

function cleanQuery() {
  const params = {}
  Object.entries(query).forEach(([key, value]) => {
    if (value === '' || value === null || value === undefined) return
    params[key] = value
  })
  return params
}

async function fetchServers({ pageNum, pageSize, ...filters }) {
  const data = await pageServers({ pageNum, pageSize, serverType: activeType.value, ...filters })
  if (activeType.value === 'REPO') {
    repoExists.value = Number(data.total || 0) > 0
  }
  return data
}

async function loadCards() {
  const seq = ++cardRequestSeq
  cardsLoading.value = true
  try {
    const data = await pageServers({
      ...cleanQuery(),
      pageNum: cardPageNum.value,
      pageSize: cardPageSize.value,
      serverType: activeType.value
    })
    if (seq !== cardRequestSeq) return
    cards.value = data?.list || []
    cardTotal.value = Number(data?.total || 0)
    if (activeType.value === 'REPO') {
      repoExists.value = cardTotal.value > 0
    }
  } catch {
    if (seq !== cardRequestSeq) return
    cards.value = []
    cardTotal.value = 0
  } finally {
    if (seq === cardRequestSeq) cardsLoading.value = false
  }
}

async function loadRepoExists() {
  const data = await pageServers({ pageNum: 1, pageSize: 1, serverType: 'REPO' })
  repoExists.value = Number(data.total || 0) > 0
}

function onViewChange(mode) {
  try {
    localStorage.setItem(VIEW_STORAGE_KEY, mode)
  } catch {
    // 忽略隐私模式等不可写场景
  }
  if (mode === 'card') {
    cardPageNum.value = 1
    loadCards()
  }
}

function onTabChange() {
  if (viewMode.value === 'list') {
    tableRef.value?.search()
  } else {
    cardPageNum.value = 1
    loadCards()
  }
}

function onSearch() {
  if (viewMode.value === 'list') {
    tableRef.value?.search()
  } else {
    cardPageNum.value = 1
    loadCards()
  }
}

function onReset() {
  Object.assign(query, INITIAL_QUERY)
  onSearch()
}

function onCardPageChange(page) {
  cardPageNum.value = page
  loadCards()
}

function onCardSizeChange(size) {
  cardPageSize.value = size
  cardPageNum.value = 1
  loadCards()
}

function refreshCurrent() {
  if (viewMode.value === 'list') {
    tableRef.value?.reload()
  } else {
    loadCards()
  }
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
  refreshCurrent()
  loadRepoExists()
}

function percent(value) {
  return value == null ? '-' : `${value}%`
}

function compactUsage(usedMb, totalMb) {
  if (usedMb == null || totalMb == null) return '-'
  if (totalMb >= 1024) return `${(usedMb / 1024).toFixed(1)}/${(totalMb / 1024).toFixed(1)} GB`
  return `${usedMb}/${totalMb} MB`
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
      refreshCurrent()
      loadRepoExists()
    })
    .catch(() => {})
}

onMounted(async () => {
  await loadRepoExists()
  if (viewMode.value === 'card') {
    loadCards()
  }
})
</script>

<style scoped>
.list-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--od-space-3);
  margin-bottom: var(--od-space-3);
}

.type-tabs {
  flex: 1;
  min-width: 180px;
}

.type-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.view-toggle :deep(.el-radio-button__inner) {
  display: inline-flex;
  align-items: center;
  gap: var(--od-space-1);
}

.toolbar-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--od-space-2);
  margin-bottom: var(--od-space-3);
}

.resource-cell {
  display: flex;
  flex-direction: column;
  gap: 0;
  font-variant-numeric: tabular-nums;
  line-height: 1.45;
}

.resource-percent {
  color: var(--od-text-primary);
  font-size: 13px;
}

.resource-detail {
  color: var(--od-text-secondary);
  font-size: 12px;
}

.cards-area {
  min-height: 160px;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: var(--od-space-5);
}

.card-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--od-space-4);
}
</style>
