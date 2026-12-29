<template>
  <div>
    <el-table
      :data="rows"
      row-key="id"
      v-loading="loading"
      @selection-change="(val) => emit('selection-change', val)"
    >
      <el-table-column v-if="selectable" type="selection" width="46" reserve-selection />
      <el-table-column v-if="showService" label="服务" min-width="150">
        <template #default="{ row }">
          <router-link :to="`/apps/${row.serviceId}`">{{ row.serviceName }}</router-link>
        </template>
      </el-table-column>
      <el-table-column label="服务器" min-width="130">
        <template #default="{ row }">
          <div>{{ row.serverName }}</div>
          <div class="sub mono">{{ row.hostIp }}</div>
        </template>
      </el-table-column>
      <el-table-column label="端口" width="80">
        <template #default="{ row }"><span class="mono">{{ row.port }}</span></template>
      </el-table-column>
      <el-table-column label="版本" width="80">
        <template #default="{ row }"><span class="mono">{{ row.versionNo || '-' }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <StatusTag :map="INSTANCE_STATUS" :value="row.instStatus" />
        </template>
      </el-table-column>
      <el-table-column label="进程号 / 安装目录" min-width="200">
        <template #default="{ row }">
          <div>{{ row.pid || '-' }}</div>
          <el-tooltip :content="row.installDir" placement="top">
            <div class="sub mono ellipsis">{{ row.installDir }}</div>
          </el-tooltip>
        </template>
      </el-table-column>
      <el-table-column label="启动时间" width="100">
        <template #default="{ row }">
          <el-tooltip v-if="row.startTime" :content="row.startTime" placement="top">
            <span class="mono">{{ shortTime(row.startTime) }}</span>
          </el-tooltip>
          <span v-else class="sub">-</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="300" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="row.instStatus === 'RUNNING'"
            link
            type="danger"
            :loading="busyId === row.id"
            @click="act('stop', row)"
          >停止</el-button>
          <el-button
            v-else
            link
            type="primary"
            :loading="busyId === row.id"
            @click="act('start', row)"
          >启动</el-button>
          <el-button link type="primary" :loading="busyId === row.id" @click="act('restart', row)">重启</el-button>
          <el-button link type="primary" @click="openLog(row)">日志</el-button>
          <el-button link type="primary" @click="openConfig(row)">配置</el-button>
          <el-button link type="warning" @click="openRollback(row)">回滚</el-button>
          <el-button link type="primary" @click="router.push(`/instances/${row.id}`)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 日志 -->
    <el-drawer v-model="logVisible" size="60%" :title="`运行日志 · 端口 ${logTarget?.port || ''}`" @closed="logText = ''">
      <div class="toolbar">
        <el-select v-model="logLines" style="width: 120px" @change="loadLog">
          <el-option :value="200" label="200 行" />
          <el-option :value="500" label="500 行" />
          <el-option :value="2000" label="2000 行" />
        </el-select>
        <el-button :icon="Refresh" @click="loadLog">刷新</el-button>
        <el-switch v-model="logAuto" active-text="自动刷新" />
        <div class="grow" />
        <el-button v-if="logTarget" link type="primary" @click="downloadLog">下载完整日志</el-button>
      </div>
      <pre class="log mono">{{ logText || '暂无日志' }}</pre>
    </el-drawer>

    <!-- 启动配置 -->
    <FormDialog v-model="configVisible" title="实例启动配置" :width="680" :submit="saveConfig">
      <el-form label-width="110px">
        <el-form-item label="JDK">
          <el-select v-model="configForm.jdkPath" filterable clearable placeholder="沿用服务器默认 JDK" style="width: 100%">
            <el-option v-for="jdk in configuredJdks" :key="jdk.major" :label="`JDK ${jdk.major}（${jdk.javaHome}）`" :value="jdk.javaHome" />
          </el-select>
          <div class="help">只能选该服务器上已扫描到的 JDK；改完需重启实例生效。</div>
        </el-form-item>
        <el-form-item label="启动命令">
          <el-input v-model="configForm.startCmd" type="textarea" :rows="2" class="mono" />
        </el-form-item>
        <el-form-item label="JVM 参数">
          <el-input v-model="configForm.jvmArgs" type="textarea" :rows="2" class="mono" placeholder="-Xms512m -Xmx512m" />
        </el-form-item>
        <el-form-item label="程序参数">
          <el-input v-model="configForm.progArgs" type="textarea" :rows="2" class="mono" />
        </el-form-item>
        <el-form-item label="环境变量">
          <el-input v-model="configForm.envJson" type="textarea" :rows="3" class="mono" :placeholder="envPlaceholder" />
        </el-form-item>
      </el-form>
    </FormDialog>

    <!-- 回滚 -->
    <FormDialog
      v-model="rollbackVisible"
      title="回滚到历史版本"
      :width="520"
      :submit="doRollback"
      confirm-text="执行回滚"
      confirm-button-type="warning"
      :confirm-disabled="!rollbackVersionId"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        class="tip"
        title="回滚会创建一个部署任务：停旧实例 → 换 jar → 启动 → 确认存活，期间服务短暂不可用。"
      />
      <el-select v-model="rollbackVersionId" placeholder="选择要回滚到的版本" style="width: 100%">
        <el-option v-for="v in rollbackTargets" :key="v.id" :label="`${v.displayVersion || v.versionNo}（上传于 ${v.uploadTime}）`" :value="v.id" />
      </el-select>
      <div v-if="!rollbackTargets.length" class="help">没有可回滚的历史版本。</div>
    </FormDialog>
  </div>
</template>

<script setup>
import { onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import FormDialog from '../../components/FormDialog.vue'
import StatusTag from '../../components/StatusTag.vue'
import { INSTANCE_STATUS } from '../../constants/status'
import {
  getInstanceLog,
  instanceLogDownloadUrl,
  listRollbackTargets,
  restartInstance,
  rollbackInstance,
  startInstance,
  stopInstance,
  updateInstanceConfig
} from '../../api/instance'
import { listJdks } from '../../api/server'

defineProps({
  rows: { type: Array, default: () => [] },
  showService: { type: Boolean, default: false },
  selectable: { type: Boolean, default: false },
  loading: { type: Boolean, default: false }
})
const emit = defineEmits(['changed', 'selection-change'])

const router = useRouter()
const envPlaceholder = '{"SPRING_PROFILES_ACTIVE":"prod"}'
const busyId = ref(null)

const logVisible = ref(false)
const logTarget = ref(null)
const logText = ref('')
const logLines = ref(200)
const logAuto = ref(false)
let logTimer = null

const configVisible = ref(false)
const configTarget = ref(null)
const configForm = ref({})
const jdks = ref([])
const configuredJdks = ref([])

const rollbackVisible = ref(false)
const rollbackTargets = ref([])
const rollbackVersionId = ref(null)
const rollbackTarget = ref(null)

/** 列表列宽有限，时间只显示 月-日 时:分，完整值放 tooltip */
function shortTime(text) {
  return text ? text.slice(5, 16) : '-'
}

async function act(action, row) {
  const verb = { start: '启动', stop: '停止', restart: '重启' }[action]
  if (action !== 'start') {
    const ok = await ElMessageBox.confirm(`确定${verb}端口 ${row.port} 的实例？`, `${verb}确认`, { type: 'warning' }).catch(
      () => false
    )
    if (!ok) return
  }
  busyId.value = row.id
  try {
    if (action === 'start') await startInstance(row.id)
    else if (action === 'stop') await stopInstance(row.id)
    else await restartInstance(row.id)
    ElMessage.success(`已提交${verb}请求，状态会自动刷新`)
    emit('changed')
  } finally {
    busyId.value = null
  }
}

async function openLog(row) {
  logTarget.value = row
  logVisible.value = true
  await loadLog()
  startLogTimer()
}

async function loadLog() {
  if (!logTarget.value) return
  logText.value = await getInstanceLog(logTarget.value.id, logLines.value)
}

function startLogTimer() {
  stopLogTimer()
  logTimer = setInterval(() => {
    if (logVisible.value && logAuto.value) {
      loadLog().catch(() => {})
    }
  }, 5000)
}

function stopLogTimer() {
  if (logTimer) {
    clearInterval(logTimer)
    logTimer = null
  }
}

function downloadLog() {
  if (logTarget.value) {
    window.open(instanceLogDownloadUrl(logTarget.value.id), '_blank')
  }
}

async function openConfig(row) {
  configTarget.value = row
  configForm.value = {
    jdkPath: row.jdkPath || '',
    startCmd: row.startCmd || '',
    jvmArgs: row.jvmArgs || '',
    progArgs: row.progArgs || '',
    envJson: row.envJson || ''
  }
  configVisible.value = true
  try {
    jdks.value = (await listJdks(row.serverId)) || []
    configuredJdks.value = jdks.value.filter((j) => j.configured)
  } catch {
    jdks.value = []
    configuredJdks.value = []
  }
}

async function saveConfig() {
  await updateInstanceConfig(configTarget.value.id, configForm.value)
  ElMessage.success('已保存，重启后生效')
  emit('changed')
}

async function openRollback(row) {
  rollbackTarget.value = row
  rollbackVersionId.value = null
  rollbackVisible.value = true
  rollbackTargets.value = (await listRollbackTargets(row.id)) || []
}

async function doRollback() {
  const taskId = await rollbackInstance(rollbackTarget.value.id, rollbackVersionId.value)
  ElMessage.success('回滚任务已创建')
  emit('changed')
  router.push(`/deploy-tasks/${taskId}`)
}

watch(logVisible, (visible) => {
  if (!visible) stopLogTimer()
})

onBeforeUnmount(stopLogTimer)
</script>

<style scoped>
.sub {
  color: var(--od-text-secondary);
  font-size: 12px;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.log {
  padding: var(--od-space-3);
  height: calc(100% - 60px);
  overflow: auto;
  border-radius: var(--od-radius-md);
  background: var(--od-bg-code);
  color: var(--od-text-code);
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}

.help {
  margin-top: var(--od-space-2);
  color: var(--od-text-secondary);
  font-size: 12px;
}

.tip {
  margin-bottom: var(--od-space-3);
}
</style>
