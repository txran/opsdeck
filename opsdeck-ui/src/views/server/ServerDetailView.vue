<template>
  <PageContainer :title="detail?.serverName || '服务器详情'" :description="detail?.hostIp || ''">
    <template #extra>
      <el-button :icon="Back" @click="router.push('/servers')">返回列表</el-button>
      <el-button v-if="detail" :icon="Edit" @click="openEdit">编辑</el-button>
    </template>

    <ContentCard title="基本信息" class="section" v-loading="loading">
      <template #extra>
        <StatusTag v-if="detail" :map="SERVER_TYPE" :value="detail.serverType" />
        <StatusTag v-if="detail" :map="ACCESS_TYPE" :value="detail.accessType" />
        <StatusTag v-if="detail" :map="ONLINE_STATUS" :value="detail.onlineStatus" />
        <el-tag v-if="isApp && detail && !detail.installRootConfigured" type="warning" disable-transitions>
          待配置实例安装目录
        </el-tag>
      </template>

      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="类型">{{ SERVER_TYPE[detail?.serverType]?.label || detail?.serverType }}</el-descriptions-item>
        <el-descriptions-item label="IP"><span class="mono">{{ detail?.hostIp }}</span></el-descriptions-item>
        <el-descriptions-item label="接入方式">{{ ACCESS_TYPE[detail?.accessType]?.label || detail?.accessType }}</el-descriptions-item>
        <el-descriptions-item label="接入端口"><span class="mono">{{ detail?.accessPort }}</span></el-descriptions-item>
        <el-descriptions-item label="SSH 用户名">{{ detail?.sshUser || '-' }}</el-descriptions-item>
        <el-descriptions-item label="凭证">
          <el-tag v-if="detail?.hasAuthSecret" type="success" disable-transitions>已设置</el-tag>
          <el-tag v-else type="info" disable-transitions>未设置</el-tag>
        </el-descriptions-item>
        <el-descriptions-item v-if="isApp" label="实例安装目录">
          <span class="mono">{{ detail?.installRoot || '未配置' }}</span>
        </el-descriptions-item>
        <el-descriptions-item v-if="isApp" label="服务端口池">
          <span v-if="detail?.servicePortStart != null && detail?.servicePortEnd != null" class="mono">
            {{ detail.servicePortStart }} ~ {{ detail.servicePortEnd }}
          </span>
          <el-tag v-else type="warning" disable-transitions>未配置</el-tag>
        </el-descriptions-item>
        <el-descriptions-item v-else label="制品库存放根目录">
          <span class="mono">{{ detail?.repoRoot || '未配置' }}</span>
        </el-descriptions-item>
        <el-descriptions-item v-if="isApp" label="默认 JDK">
          {{ detail?.defaultJdkMajor ? `JDK ${detail.defaultJdkMajor}` : '未选择' }}
        </el-descriptions-item>
        <el-descriptions-item label="操作系统">{{ detail?.osName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="CPU 架构">{{ detail?.cpuArch || '-' }}</el-descriptions-item>
        <el-descriptions-item label="CPU 核数">{{ detail?.cpuCores || '-' }}</el-descriptions-item>
        <el-descriptions-item label="最后探测"><span class="mono">{{ detail?.lastHeartbeatTime || '-' }}</span></el-descriptions-item>
        <el-descriptions-item label="创建时间"><span class="mono">{{ detail?.createTime || '-' }}</span></el-descriptions-item>
      </el-descriptions>
    </ContentCard>

    <ContentCard class="section">
      <el-tabs v-model="tab">
        <el-tab-pane v-if="isApp" name="instances">
          <template #label>实例（{{ instances.length }}）</template>
          <div class="tab-note">
            <span class="muted">这台服务器上部署的全部实例，可以跨服务查看和操作。</span>
          </div>
          <InstanceTable :rows="instances" show-service @changed="loadInstances" />
        </el-tab-pane>

        <el-tab-pane label="指标" name="metrics" lazy>
          <div class="tab-note">
            <el-radio-group v-model="metricRange" size="small" @change="loadMetrics">
              <el-radio-button value="1h">1 小时</el-radio-button>
              <el-radio-button value="24h">24 小时</el-radio-button>
              <el-radio-button value="7d">7 天</el-radio-button>
            </el-radio-group>
            <span class="muted">平台按系统设置里的采集间隔主动拉取，1h 为原始值，24h/7d 为小时聚合。</span>
          </div>

          <div class="kpis">
            <StatCard label="CPU" :value="latest.cpu != null ? `${latest.cpu}%` : '-'" tone="primary" />
            <StatCard label="内存" :value="usageText(latest.mem, latest.memUsedMb, latest.memTotalMb)" tone="warning" />
            <StatCard label="磁盘（全部挂载点合计）" :value="usageText(latest.disk, latest.diskUsedMb, latest.diskTotalMb)" tone="success" />
          </div>

          <div v-show="points.length" ref="chartEl" class="chart" />
          <el-empty v-if="!points.length" description="还没有采集到指标，等一个采集周期再看" />
        </el-tab-pane>

        <el-tab-pane v-if="isApp" name="jdk" lazy>
          <template #label>JDK（{{ configuredCount }}）</template>
          <div class="tab-note">
            <el-button type="primary" :loading="scanning" @click="doScan">
              {{ scanning ? '扫描中…' : '全盘扫描' }}
            </el-button>
            <span class="muted">扫描结果按主版本 8/11/17/21 归位，每台服务器只保留一个默认 JDK。</span>
          </div>
          <el-alert
            v-if="scanState && scanState.status !== 'IDLE'"
            :type="scanAlertType"
            :closable="false"
            show-icon
            class="scan-alert"
            :title="scanText"
          />
          <el-table :data="jdks">
            <el-table-column label="主版本" width="100">
              <template #default="{ row }"><span class="mono">JDK {{ row.major }}</span></template>
            </el-table-column>
            <el-table-column label="JAVA_HOME" min-width="360" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.javaHome || '-' }}</span></template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <StatusTag :map="JDK_CONFIG_STATUS" :value="row.configured ? 'CONFIGURED' : 'UNCONFIGURED'" />
              </template>
            </el-table-column>
            <el-table-column label="默认" width="90">
              <template #default="{ row }">
                <el-tag v-if="row.isDefault" type="success" disable-transitions>默认</el-tag>
                <el-button v-else-if="row.configured" link type="primary" @click="markDefault(row)">设为默认</el-button>
                <span v-else>-</span>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane v-if="isAgent" label="Agent" name="agent" lazy>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="Agent 标识">
              <span class="mono">{{ detail?.agentId || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="Agent 版本">{{ detail?.agentVersion || '-' }}</el-descriptions-item>
            <el-descriptions-item label="最后探测"><span class="mono">{{ detail?.lastHeartbeatTime || '-' }}</span></el-descriptions-item>
            <el-descriptions-item label="已注册">{{ detail?.agentId ? '是' : '否' }}</el-descriptions-item>
          </el-descriptions>

          <div class="agent-block">
            <div class="block-title">安装命令</div>
            <div class="muted">
              先生成一次性注册码（24 小时内有效），再把命令贴到目标机器上执行。
              Agent 自带裁剪运行时，目标机器不需要装 JDK。
            </div>
            <div class="tab-note">
              <el-button type="primary" :loading="codeLoading" @click="genCode">生成注册码</el-button>
              <el-button v-if="registerCode" :icon="CopyDocument" @click="copyCmd">复制命令</el-button>
              <el-button v-if="detail?.agentId" type="danger" plain @click="resetToken">重置令牌</el-button>
            </div>
            <pre v-if="registerCode" class="code mono">{{ installCmd }}</pre>
            <pre v-else class="code muted-code">生成注册码后这里会出现安装命令</pre>
            <el-alert
              type="warning"
              :closable="false"
              show-icon
              title="平台需要能访问本机的这个 Agent 端口；不通时请检查防火墙、安全组或 SELinux。"
              class="scan-alert"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </ContentCard>

    <ServerFormDialog v-if="dialog.server" v-model="dialog.visible" :server="dialog.server" @saved="load" />
  </PageContainer>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, CopyDocument, Edit } from '@element-plus/icons-vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([LineChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import StatCard from '../../components/StatCard.vue'
import InstanceTable from '../instance/InstanceTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import ServerFormDialog from './ServerFormDialog.vue'
import { ACCESS_TYPE, JDK_CONFIG_STATUS, ONLINE_STATUS, SERVER_TYPE } from '../../constants/status'
import { readToken } from '../../utils/theme'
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
import { listInstances } from '../../api/instance'

const route = useRoute()
const router = useRouter()
const serverId = route.params.id

const loading = ref(false)
const detail = ref(null)
const dialog = reactive({ visible: false, server: null })
const tab = ref('instances')

const isApp = computed(() => detail.value?.serverType === 'APP')
const isAgent = computed(() => detail.value?.accessType === 'AGENT')

// ---- 实例 ----
const instances = ref([])

async function loadInstances() {
  if (!isApp.value) return
  instances.value = (await listInstances({ serverId })) || []
}

// ---- 指标 ----
const metricRange = ref('1h')
const points = ref([])
const chartEl = ref(null)
let chart = null

const latest = computed(() => points.value[points.value.length - 1] || {})

function usageText(percentValue, usedMb, totalMb) {
  if (percentValue == null && usedMb == null) return '-'
  const ratio = percentValue == null ? '' : `${percentValue}%`
  const absolute = usedMb == null || totalMb == null
    ? ''
    : `（${fmtMb(usedMb)} / ${fmtMb(totalMb)}）`
  return ratio + absolute
}

function fmtMb(mb) {
  if (mb == null) return '-'
  if (mb >= 1024) return `${(mb / 1024).toFixed(1)} GB`
  return `${mb} MB`
}

async function loadMetrics() {
  points.value = (await getServerMetrics(serverId, metricRange.value)) || []
  await nextTick()
  renderChart()
}

function renderChart() {
  if (!chartEl.value) return
  if (!chart) chart = echarts.init(chartEl.value)
  const labels = points.value.map((p) => (p.time || '').slice(5, 16))
  const cpuColor = readToken('--od-color-primary', '#2563EB')
  const memColor = readToken('--od-color-warning', '#D97706')
  const diskColor = readToken('--od-color-success', '#16A34A')
  const textColor = readToken('--od-text-secondary', '#64748B')
  const borderColor = readToken('--od-border-color', '#DCE3EE')
  chart.setOption({
    grid: { left: 48, right: 24, top: 32, bottom: 32 },
    tooltip: { trigger: 'axis' },
    legend: { data: ['CPU', '内存', '磁盘'], right: 0, top: 0, textStyle: { color: textColor } },
    xAxis: {
      type: 'category',
      data: labels,
      boundaryGap: false,
      axisLabel: { color: textColor },
      axisLine: { lineStyle: { color: borderColor } }
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 100,
      axisLabel: { formatter: '{value}%', color: textColor },
      splitLine: { lineStyle: { color: borderColor } }
    },
    series: [
      { name: 'CPU', type: 'line', smooth: true, showSymbol: false, data: points.value.map((p) => p.cpu), lineStyle: { color: cpuColor }, itemStyle: { color: cpuColor } },
      { name: '内存', type: 'line', smooth: true, showSymbol: false, data: points.value.map((p) => p.mem), lineStyle: { color: memColor }, itemStyle: { color: memColor } },
      { name: '磁盘', type: 'line', smooth: true, showSymbol: false, data: points.value.map((p) => p.disk), lineStyle: { color: diskColor }, itemStyle: { color: diskColor } }
    ]
  }, true)
  chart.resize()
}

// ---- JDK ----
const jdks = ref([])
const scanning = ref(false)
const scanState = ref(null)
let scanTimer = null

const configuredCount = computed(() => jdks.value.filter((j) => j.configured).length)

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
    return `扫描完成：发现 ${s.found} 个 JDK，归位 ${s.configured} 个主版本${s.message ? `（${s.message}）` : ''}`
  }
  if (s.status === 'FAIL') return `扫描失败：${s.message || '未知原因'}`
  return ''
})

async function loadJdks() {
  if (!isApp.value) return
  jdks.value = (await listJdks(serverId)) || []
}

async function loadScanState() {
  if (!isApp.value) return
  scanState.value = await scanJdksState(serverId)
  scanning.value = scanState.value?.status === 'RUNNING'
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
  if (scanState.value?.status !== 'RUNNING') {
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
  } catch {
    scanning.value = false
  }
}

async function markDefault(row) {
  await setDefaultJdk(serverId, row.major)
  ElMessage.success(`已把 JDK ${row.major} 设为默认`)
  await Promise.all([load(), loadJdks()])
}

// ---- Agent 安装 ----
const registerCode = ref('')
const codeLoading = ref(false)
const platformBase = window.location.origin

const installCmd = computed(() => {
  if (!registerCode.value) return ''
  return `curl -fsSL ${platformBase}/api/agent/v1/install.sh | sh -s -- `
    + `--server ${platformBase} --code ${registerCode.value} --port ${detail.value?.accessPort || 9781}`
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
  } catch {
    ElMessage.warning('浏览器不允许自动复制，请手动选中命令复制')
  }
}

async function resetToken() {
  const ok = await ElMessageBox.confirm(
    '平台会先让 Agent 落盘新令牌，成功后才更新库；Agent 离线时操作会失败。继续？',
    '重置令牌',
    { type: 'warning' }
  ).catch(() => false)
  if (!ok) return
  await resetAgentToken(serverId)
  ElMessage.success('令牌已重置，Agent 已落盘新令牌')
}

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
  if (isApp.value) {
    tab.value = 'instances'
    await Promise.all([loadInstances(), loadJdks(), loadScanState()])
  } else {
    tab.value = 'metrics'
  }
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  if (scanTimer) clearInterval(scanTimer)
  window.removeEventListener('resize', onResize)
  chart?.dispose()
})
</script>

<style scoped>
.section {
  margin-bottom: var(--od-space-4);
}

.tab-note {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--od-space-2);
  margin-bottom: var(--od-space-3);
}

.muted {
  color: var(--od-text-secondary);
  font-size: 13px;
}

.kpis {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--od-space-4);
  margin-bottom: var(--od-space-3);
}

.chart {
  width: 100%;
  height: 280px;
}

.scan-alert {
  margin: var(--od-space-2) 0;
}

.agent-block {
  margin-top: var(--od-space-5);
}

.block-title {
  margin-bottom: var(--od-space-1);
  font-weight: 600;
}

.code {
  margin-top: var(--od-space-3);
  padding: var(--od-space-3);
  border-radius: var(--od-radius-md);
  background: var(--od-bg-code);
  color: var(--od-text-code);
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}

.muted-code {
  background: var(--od-bg-subtle);
  color: var(--od-text-secondary);
}
</style>
