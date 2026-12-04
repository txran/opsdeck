<template>
  <div class="page">
    <div class="toolbar">
      <el-button :icon="Back" @click="router.push('/servers')">返回列表</el-button>
    </div>

    <el-card v-loading="loading">
      <template #header>
        <div class="toolbar">
          <span class="name">{{ detail?.serverName }}</span>
          <StatusTag v-if="detail" :map="ACCESS_TYPE" :value="detail.accessType" />
          <StatusTag v-if="detail" :map="ONLINE_STATUS" :value="detail.onlineStatus" />
          <el-tag v-if="detail && !detail.installRootConfigured" type="warning" disable-transitions>待配置实例安装目录</el-tag>
          <div class="grow" />
          <el-button v-if="detail" :icon="Edit" @click="openEdit">编辑</el-button>
        </div>
      </template>

      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="IP">{{ detail?.hostIp }}</el-descriptions-item>
        <el-descriptions-item label="接入方式">{{ ACCESS_TYPE[detail?.accessType]?.label || detail?.accessType }}</el-descriptions-item>
        <el-descriptions-item label="SSH 端口">{{ detail?.sshPort }}</el-descriptions-item>
        <el-descriptions-item label="SSH 用户名">{{ detail?.sshUser || '-' }}</el-descriptions-item>
        <el-descriptions-item label="凭证">
          <el-tag v-if="detail?.hasAuthSecret" type="success" disable-transitions>已设置</el-tag>
          <el-tag v-else type="info" disable-transitions>未设置</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="实例安装目录">
          <span class="mono">{{ detail?.installRoot || '未配置' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="操作系统">{{ detail?.osName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="CPU 架构">{{ detail?.cpuArch || '-' }}</el-descriptions-item>
        <el-descriptions-item label="规格">
          {{ detail?.cpuCores ? `${detail.cpuCores} 核 / ${memText} / 磁盘 ${diskText}` : '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="最后心跳">{{ detail?.lastHeartbeatTime || '-' }}</el-descriptions-item>
        <el-descriptions-item label="分组">{{ detail?.groupName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="标签">{{ detail?.tags || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="2">{{ detail?.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-tabs v-model="tab" class="tabs">
        <!-- 实例放第一位：运维打开一台服务器，先要知道它上面跑了什么 -->
        <el-tab-pane name="instances">
          <template #label>实例（{{ instances.length }}）</template>
          <div class="toolbar">
            <span class="muted">这台服务器上部署的全部实例，可以跨服务查看和操作。</span>
          </div>
          <InstanceTable :rows="instances" show-app @changed="loadInstances" />
        </el-tab-pane>

        <el-tab-pane label="指标" name="metrics" lazy>
          <div class="toolbar">
            <el-radio-group v-model="metricRange" size="small" @change="loadMetrics">
              <el-radio-button value="1h">1 小时</el-radio-button>
              <el-radio-button value="24h">24 小时</el-radio-button>
              <el-radio-button value="7d">7 天</el-radio-button>
            </el-radio-group>
            <div class="grow" />
            <span class="muted">每 60 秒采集一次，SSH 模式由平台定时采集，Agent 模式由 Agent 随心跳上报。</span>
          </div>

          <div class="kpis">
            <div class="kpi">
              <div class="kpi-label">CPU</div>
              <div class="kpi-value mono">{{ latest.cpu != null ? latest.cpu + '%' : '-' }}</div>
            </div>
            <div class="kpi">
              <div class="kpi-label">内存</div>
              <div class="kpi-value mono">{{ latest.mem != null ? latest.mem + '%' : '-' }}</div>
            </div>
            <div class="kpi">
              <div class="kpi-label">磁盘</div>
              <div class="kpi-value mono">{{ latest.disk != null ? latest.disk + '%' : '-' }}</div>
            </div>
          </div>

          <div v-show="points.length" ref="chartEl" class="chart" />
          <el-empty v-if="!points.length" description="还没有采集到指标，等一个采集周期（约 1 分钟）再看" />
        </el-tab-pane>

        <el-tab-pane name="jdk" lazy>
          <template #label>JDK（{{ jdks.length }}）</template>
          <div class="toolbar">
            <el-button type="primary" :loading="scanning" @click="doScan">
              {{ scanning ? '扫描中…' : '全盘扫描' }}
            </el-button>
            <span class="muted">
              首次部署前先扫描，再从结果里选一个默认 JDK；扫描只读目录、不装 JDK。
            </span>
          </div>
          <el-alert
            v-if="scanState && scanState.status !== 'IDLE'"
            :type="scanAlertType"
            :closable="false"
            show-icon
            class="scan-alert"
            :title="scanText"
          />
          <el-table :data="jdks" border stripe size="small">
            <el-table-column label="路径" min-width="360" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.jdkPath }}</span></template>
            </el-table-column>
            <el-table-column label="版本" width="120">
              <template #default="{ row }"><span class="mono">{{ row.jdkVersion }}</span></template>
            </el-table-column>
            <el-table-column prop="majorVersion" label="主版本" width="90" />
            <el-table-column prop="vendor" label="厂商" width="110" />
            <el-table-column label="默认" width="90">
              <template #default="{ row }">
                <el-tag v-if="isDefault(row)" type="success" disable-transitions>默认</el-tag>
                <el-button v-else link type="primary" @click="markDefault(row)">设为默认</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane v-if="detail?.accessType === 'AGENT'" label="Agent" name="agent" lazy>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="Agent 标识">
              <span class="mono">{{ detail?.agentId || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="Agent 版本">{{ detail?.agentVersion || '-' }}</el-descriptions-item>
            <el-descriptions-item label="最后心跳">{{ detail?.lastHeartbeatTime || '-' }}</el-descriptions-item>
            <el-descriptions-item label="已注册">{{ detail?.agentId ? '是' : '否' }}</el-descriptions-item>
          </el-descriptions>

          <div class="agent-block">
            <div class="block-title">安装命令</div>
            <div class="muted">
              先点下面的按钮生成一次性注册码（24 小时内有效），再把命令贴到目标机器上执行。
              Agent 是静态裁剪的运行时，目标机器不需要装 JDK。
            </div>
            <div class="toolbar">
              <el-button type="primary" :loading="codeLoading" @click="genCode">生成注册码</el-button>
              <el-button v-if="registerCode" :icon="CopyDocument" @click="copyCmd">复制命令</el-button>
              <el-button v-if="detail?.agentId" type="danger" plain @click="resetToken">重置令牌</el-button>
            </div>
            <pre v-if="registerCode" class="code">{{ installCmd }}</pre>
            <pre v-else class="code muted-code">生成注册码后这里会出现安装命令</pre>
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <ServerFormDialog v-if="dialog.server" v-model="dialog.visible" :server="dialog.server" @saved="load" />
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, CopyDocument, Edit } from '@element-plus/icons-vue'
// 按需引入，避免把整个 echarts（1MB）打进这个页面的 chunk
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([LineChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])
import InstanceTable from '../instance/InstanceTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import ServerFormDialog from './ServerFormDialog.vue'
import { ACCESS_TYPE, ONLINE_STATUS } from '../../constants/status'
import {
  createRegisterCode,
  getServer,
  getServerMetrics,
  listJdks,
  resetAgentToken,
  scanJdks,
  scanJdksState,
  setDefaultJdk
} from '../../api/server'
import { listInstancesByServer } from '../../api/instance'

const route = useRoute()
const router = useRouter()
const serverId = route.params.id

const loading = ref(false)
const detail = ref(null)
const dialog = reactive({ visible: false, server: null })
const tab = ref('instances')

// ---- 实例 ----
const instances = ref([])

async function loadInstances() {
  const rows = await listInstancesByServer(serverId)
  // 这台机器的实例数通常不多，直接一次取完，不做分页
  instances.value = Array.isArray(rows) ? rows : rows?.list || []
}

// ---- 指标 ----
const metricRange = ref('1h')
const points = ref([])
const chartEl = ref(null)
let chart = null

const latest = computed(() => {
  const last = points.value[points.value.length - 1]
  return { cpu: last?.cpu ?? null, mem: last?.mem ?? null, disk: last?.disk ?? null }
})

async function loadMetrics() {
  points.value = (await getServerMetrics(serverId, metricRange.value)) || []
  await nextTick()
  renderChart()
}

function renderChart() {
  if (!chartEl.value) return
  if (!chart) chart = echarts.init(chartEl.value)
  const labels = points.value.map((p) => (p.time || '').slice(11, 16) || (p.time || '').slice(5, 16))
  chart.setOption({
    grid: { left: 48, right: 24, top: 32, bottom: 32 },
    tooltip: { trigger: 'axis' },
    legend: { data: ['CPU', '内存', '磁盘'], right: 0, top: 0 },
    xAxis: { type: 'category', data: labels, boundaryGap: false },
    yAxis: { type: 'value', min: 0, max: 100, axisLabel: { formatter: '{value}%' } },
    series: [
      { name: 'CPU', type: 'line', smooth: true, showSymbol: false, data: points.value.map((p) => p.cpu), lineStyle: { color: '#409eff' }, itemStyle: { color: '#409eff' } },
      { name: '内存', type: 'line', smooth: true, showSymbol: false, data: points.value.map((p) => p.mem), lineStyle: { color: '#e6a23c' }, itemStyle: { color: '#e6a23c' } },
      { name: '磁盘', type: 'line', smooth: true, showSymbol: false, data: points.value.map((p) => p.disk), lineStyle: { color: '#67c23a' }, itemStyle: { color: '#67c23a' } }
    ]
  }, true)
  chart.resize()
}

// ---- JDK ----
const jdks = ref([])
const scanning = ref(false)
const scanState = ref(null)
let scanTimer = null

const scanAlertType = computed(() => {
  const s = scanState.value?.status
  if (s === 'SUCCESS') return 'success'
  if (s === 'FAIL') return 'error'
  return 'info'
})

const scanText = computed(() => {
  const s = scanState.value
  if (!s) return ''
  if (s.status === 'RUNNING') return '正在扫描，全盘遍历可能要几十秒…'
  if (s.status === 'SUCCESS') {
    return `扫描完成：发现 ${s.found} 个，新增 ${s.added} 个，更新 ${s.updated} 个${s.message ? `（${s.message}）` : ''}`
  }
  if (s.status === 'FAIL') return `扫描失败：${s.message || '未知原因'}`
  return ''
})

async function loadJdks() {
  jdks.value = (await listJdks(serverId)) || []
}

async function loadScanState() {
  scanState.value = await scanJdksState(serverId)
  scanning.value = !!scanState.value?.running
  if (scanning.value && !scanTimer) {
    scanTimer = setInterval(pollScan, 2000)
  }
  if (!scanning.value && scanTimer) {
    clearInterval(scanTimer)
    scanTimer = null
  }
}

async function pollScan() {
  scanState.value = await scanJdksState(serverId)
  if (!scanState.value?.running) {
    scanning.value = false
    clearInterval(scanTimer)
    scanTimer = null
    await loadJdks()
    await load()
    ElMessage.success(scanText.value || '扫描完成')
  }
}

async function doScan() {
  scanning.value = true
  try {
    await scanJdks(serverId)
    ElMessage.info('已开始扫描，请稍候')
    await loadScanState()
  } catch (e) {
    scanning.value = false
  }
}

function isDefault(row) {
  return detail.value?.defaultJdkId != null && String(detail.value.defaultJdkId) === String(row.id)
}

async function markDefault(row) {
  await setDefaultJdk(serverId, row.id)
  ElMessage.success(`已把 ${row.jdkVersion} 设为默认 JDK`)
  await load()
}

// ---- Agent 安装 ----
const registerCode = ref('')
const codeLoading = ref(false)

const platformBase = window.location.origin

const installCmd = computed(() => {
  if (!registerCode.value) return ''
  return `curl -fsSL ${platformBase}/api/agent/v1/install.sh | sh -s -- --server ${platformBase} --code ${registerCode.value}`
})

async function genCode() {
  codeLoading.value = true
  try {
    registerCode.value = await createRegisterCode()
  } finally {
    codeLoading.value = false
  }
}

async function copyCmd() {
  try {
    await navigator.clipboard.writeText(installCmd.value)
    ElMessage.success('命令已复制')
  } catch (e) {
    ElMessage.warning('浏览器不允许自动复制，请手动选中命令复制')
  }
}

async function resetToken() {
  const ok = await ElMessageBox.confirm(
    '重置后旧令牌立即失效，机器上的 Agent 必须用新令牌重新配置才能继续上报。继续？',
    '重置令牌',
    { type: 'warning' }
  ).catch(() => false)
  if (!ok) return
  const token = await resetAgentToken(serverId)
  await ElMessageBox.alert(`新令牌（只显示这一次，请立即保存）：\n${token}`, '新令牌', {
    confirmButtonText: '我已保存'
  })
}

// ---- 规格展示 ----
const memText = computed(() => (detail.value?.memTotalMb ? `${(detail.value.memTotalMb / 1024).toFixed(0)}GB` : '-'))
const diskText = computed(() => (detail.value?.diskTotalMb ? `${(detail.value.diskTotalMb / 1024).toFixed(0)}GB` : '-'))

// ---- 加载 ----
async function load() {
  loading.value = true
  try {
    detail.value = await getServer(serverId)
  } finally {
    loading.value = false
  }
}

function openEdit() {
  dialog.server = { ...detail.value }
  dialog.visible = true
}

// 指标 tab 首次激活时容器才有尺寸，这时再画图
watch(tab, async (val) => {
  if (val === 'metrics') {
    await nextTick()
    if (!points.value.length) {
      await loadMetrics()
    } else {
      renderChart()
    }
  }
  if (val === 'jdk' && !jdks.value.length) {
    await loadJdks()
  }
})

function onResize() {
  chart?.resize()
}

onMounted(async () => {
  await load()
  await Promise.all([loadInstances(), loadJdks(), loadScanState()])
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  if (scanTimer) clearInterval(scanTimer)
  window.removeEventListener('resize', onResize)
  chart?.dispose()
})
</script>

<style scoped>
.name {
  font-size: 16px;
  font-weight: 600;
}

.tabs {
  margin-top: 16px;
}

.muted {
  color: #909399;
  font-size: 13px;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}

.kpis {
  display: flex;
  gap: 16px;
  margin-bottom: 12px;
}

.kpi {
  flex: 0 0 160px;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  padding: 10px 14px;
}

.kpi-label {
  color: #909399;
  font-size: 12px;
}

.kpi-value {
  font-size: 22px;
  font-weight: 600;
  margin-top: 4px;
}

.chart {
  height: 280px;
  width: 100%;
}

.scan-alert {
  margin-bottom: 12px;
}

.agent-block {
  margin-top: 20px;
}

.block-title {
  font-weight: 600;
  margin-bottom: 6px;
}

.code {
  background: #1f2d3d;
  color: #e6e6e6;
  padding: 12px 14px;
  border-radius: 4px;
  font-family: Menlo, Consolas, monospace;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
  margin-top: 10px;
}

.muted-code {
  background: #f5f7fa;
  color: #909399;
}
</style>
