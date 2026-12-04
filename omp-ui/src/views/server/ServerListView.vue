<template>
  <div class="page">
    <el-card>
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
        <el-input v-model="query.groupName" placeholder="分组" clearable style="width: 140px" @keyup.enter="search" @clear="search" />
        <el-button type="primary" @click="search">查询</el-button>
        <div class="grow" />
        <el-button type="primary" :icon="Plus" @click="openCreate">新增服务器</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe>
        <el-table-column label="名称" min-width="160">
          <template #default="{ row }">
            <router-link :to="`/servers/${row.id}`">{{ row.serverName }}</router-link>
          </template>
        </el-table-column>
        <el-table-column prop="hostIp" label="IP" min-width="130" />
        <el-table-column label="接入方式" width="110">
          <template #default="{ row }">
            <StatusTag :map="ACCESS_TYPE" :value="row.accessType" />
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <StatusTag :map="ONLINE_STATUS" :value="row.onlineStatus" />
          </template>
        </el-table-column>
        <el-table-column label="实例安装目录" min-width="200">
          <template #default="{ row }">
            <span v-if="row.installRootConfigured" class="mono">{{ row.installRoot }}</span>
            <el-tag v-else type="warning" disable-transitions>待配置</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="osName" label="操作系统" min-width="140" show-overflow-tooltip />
        <el-table-column prop="groupName" label="分组" width="110" />
        <el-table-column prop="createTime" label="创建时间" width="170" />
        <el-table-column label="操作" width="170" fixed="right">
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

    <ServerFormDialog v-model="dialog.visible" :server="dialog.server" @saved="load" />
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { pageServers, removeServer } from '../../api/server'
import { ACCESS_TYPE, ONLINE_STATUS } from '../../constants/status'
import StatusTag from '../../components/StatusTag.vue'
import ServerFormDialog from './ServerFormDialog.vue'

const loading = ref(false)
const rows = ref([])
const total = ref(0)

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  accessType: '',
  onlineStatus: '',
  groupName: ''
})

const dialog = reactive({ visible: false, server: null })

async function load() {
  loading.value = true
  try {
    const params = { ...query }
    Object.keys(params).forEach((k) => {
      if (params[k] === '') delete params[k]
    })
    const data = await pageServers(params)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

/** 条件变化后回到第一页 */
function search() {
  query.pageNum = 1
  load()
}

function openCreate() {
  dialog.server = null
  dialog.visible = true
}

function openEdit(row) {
  dialog.server = { ...row }
  dialog.visible = true
}

/** 删除必须二次确认；后端若有运行中的实例会拒绝并给出原因（PRD FR-03、EX-15） */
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
    })
    .catch(() => {})
}

onMounted(load)
</script>
