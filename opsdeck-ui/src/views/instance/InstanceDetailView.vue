<template>
  <div class="page" v-loading="loading">
    <div class="toolbar">
      <el-button :icon="Back" @click="back">返回</el-button>
      <div class="grow" />
      <el-button v-if="detail.instStatus === 'RUNNING'" type="danger" :loading="busy" @click="act('stop')">停止</el-button>
      <el-button v-else type="primary" :loading="busy" @click="act('start')">启动</el-button>
      <el-button :loading="busy" @click="act('restart')">重启</el-button>
      <el-button type="warning" plain @click="openRollback">回滚</el-button>
    </div>

    <el-card>
      <template #header>
        <div class="toolbar">
          <span class="name">{{ detail.serviceName }} · 端口 {{ detail.port }}</span>
          <StatusTag :map="INSTANCE_STATUS" :value="detail.instStatus" />
          <span class="muted mono">{{ detail.serverName }}（{{ detail.hostIp }}）</span>
        </div>
      </template>

      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="服务编码">{{ detail.serviceCode || '-' }}</el-descriptions-item>
        <el-descriptions-item label="当前版本"><span class="mono">{{ detail.versionNo || '-' }}</span></el-descriptions-item>
        <el-descriptions-item label="进程号">{{ detail.pid || '-' }}</el-descriptions-item>
        <el-descriptions-item label="进程内存">{{ detail.pidMemMb != null ? `${detail.pidMemMb} MB` : '-' }}</el-descriptions-item>
        <el-descriptions-item label="启动时间">{{ detail.startTime || '-' }}</el-descriptions-item>
        <el-descriptions-item label="来源">{{ detail.sourceType || '-' }}</el-descriptions-item>
        <el-descriptions-item label="JDK（JAVA_HOME）" :span="2">
          <span class="mono">{{ detail.jdkPath || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="安装目录" :span="2">
          <span class="mono">{{ detail.installDir || '-' }}</span>
        </el-descriptions-item>
      </el-descriptions>

      <el-tabs v-model="tab" class="tabs">
        <el-tab-pane label="启动配置" name="config">
          <div class="toolbar">
            <el-button type="primary" plain @click="openConfig">编辑配置</el-button>
            <span class="muted">修改后需重启实例生效；停服/启动沿用实例自己的配置。</span>
          </div>
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="启动命令"><span class="mono small">{{ detail.startCmd || '-' }}</span></el-descriptions-item>
            <el-descriptions-item label="JVM 参数"><span class="mono small">{{ detail.jvmArgs || '-' }}</span></el-descriptions-item>
            <el-descriptions-item label="程序参数"><span class="mono small">{{ detail.progArgs || '-' }}</span></el-descriptions-item>
            <el-descriptions-item label="环境变量"><span class="mono small">{{ detail.envJson || '-' }}</span></el-descriptions-item>
          </el-descriptions>
        </el-tab-pane>

        <el-tab-pane label="日志" name="log">
          <div class="toolbar">
            <el-button :icon="Refresh" @click="loadLog">刷新</el-button>
            <el-button link type="primary" @click="downloadLog">下载完整日志</el-button>
          </div>
          <pre class="log mono">{{ logText || '暂无日志' }}</pre>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="configVisible" title="编辑实例启动配置" width="680px" :close-on-click-modal="false">
      <el-form label-width="110px">
        <el-form-item label="JDK">
          <el-select v-model="configForm.jdkPath" filterable clearable placeholder="沿用服务器默认 JDK" style="width: 100%">
            <el-option v-for="jdk in configuredJdks" :key="jdk.major"
                       :label="`JDK ${jdk.major}（${jdk.javaHome}）`" :value="jdk.javaHome" />
          </el-select>
        </el-form-item>
        <el-form-item label="启动命令">
          <el-input v-model="configForm.startCmd" type="textarea" :rows="2" class="mono" />
        </el-form-item>
        <el-form-item label="JVM 参数">
          <el-input v-model="configForm.jvmArgs" type="textarea" :rows="2" class="mono" />
        </el-form-item>
        <el-form-item label="程序参数">
          <el-input v-model="configForm.progArgs" type="textarea" :rows="2" class="mono" />
        </el-form-item>
        <el-form-item label="环境变量">
          <el-input v-model="configForm.envJson" type="textarea" :rows="3" class="mono" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="configVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveConfig">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="rollbackVisible" title="回滚到历史版本" width="520px">
      <el-alert type="warning" :closable="false" show-icon class="tip"
                title="回滚会创建部署任务：停旧实例 → 换 jar → 启动 → 确认存活。" />
      <el-select v-model="rollbackVersionId" placeholder="选择要回滚到的版本" style="width: 100%">
        <el-option v-for="v in rollbackTargets" :key="v.id"
                   :label="`${v.displayVersion || v.versionNo}（上传于 ${v.uploadTime || '-'}）`" :value="v.id" />
      </el-select>
      <div v-if="!rollbackTargets.length" class="help">没有可回滚的历史版本。</div>
      <template #footer>
        <el-button @click="rollbackVisible = false">取消</el-button>
        <el-button type="warning" :disabled="!rollbackVersionId" :loading="rollingBack" @click="doRollback">执行回滚</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, Refresh } from '@element-plus/icons-vue'
import StatusTag from '../../components/StatusTag.vue'
import { INSTANCE_STATUS } from '../../constants/status'
import {
  getInstance,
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

const route = useRoute()
const router = useRouter()
const instanceId = route.params.id

const loading = ref(false)
const busy = ref(false)
const tab = ref('config')
const detail = ref({})
const logText = ref('')

const configVisible = ref(false)
const configForm = reactive({ jdkPath: '', startCmd: '', jvmArgs: '', progArgs: '', envJson: '' })
const configuredJdks = ref([])
const saving = ref(false)

const rollbackVisible = ref(false)
const rollbackTargets = ref([])
const rollbackVersionId = ref(null)
const rollingBack = ref(false)

async function load() {
  loading.value = true
  try {
    detail.value = (await getInstance(instanceId)) || {}
  } finally {
    loading.value = false
  }
}

function back() {
  if (detail.value.serviceId) {
    router.push(`/apps/${detail.value.serviceId}`)
  } else if (detail.value.serverId) {
    router.push(`/servers/${detail.value.serverId}`)
  } else {
    router.push('/apps')
  }
}

async function act(action) {
  const verb = { start: '启动', stop: '停止', restart: '重启' }[action]
  if (action !== 'start') {
    const ok = await ElMessageBox.confirm(`确定${verb}端口 ${detail.value.port} 的实例？`, `${verb}确认`, { type: 'warning' })
      .catch(() => false)
    if (!ok) return
  }
  busy.value = true
  try {
    if (action === 'start') await startInstance(instanceId)
    else if (action === 'stop') await stopInstance(instanceId)
    else await restartInstance(instanceId)
    ElMessage.success(`已提交${verb}请求`)
    await load()
  } finally {
    busy.value = false
  }
}

async function loadLog() {
  logText.value = await getInstanceLog(instanceId, 500)
}

function downloadLog() {
  window.open(instanceLogDownloadUrl(instanceId), '_blank')
}

async function openConfig() {
  Object.assign(configForm, {
    jdkPath: detail.value.jdkPath || '',
    startCmd: detail.value.startCmd || '',
    jvmArgs: detail.value.jvmArgs || '',
    progArgs: detail.value.progArgs || '',
    envJson: detail.value.envJson || ''
  })
  configVisible.value = true
  try {
    const jdks = (await listJdks(detail.value.serverId)) || []
    configuredJdks.value = jdks.filter((j) => j.configured)
  } catch (e) {
    configuredJdks.value = []
  }
}

async function saveConfig() {
  saving.value = true
  try {
    await updateInstanceConfig(instanceId, { ...configForm })
    ElMessage.success('已保存，重启后生效')
    configVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function openRollback() {
  rollbackVersionId.value = null
  rollbackVisible.value = true
  rollbackTargets.value = (await listRollbackTargets(instanceId)) || []
}

async function doRollback() {
  rollingBack.value = true
  try {
    const taskId = await rollbackInstance(instanceId, rollbackVersionId.value)
    ElMessage.success('回滚任务已创建')
    rollbackVisible.value = false
    router.push(`/deploy-tasks/${taskId}`)
  } finally {
    rollingBack.value = false
  }
}

onMounted(async () => {
  await load()
  await loadLog()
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

.name {
  font-size: 16px;
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.mono {
  font-family: Menlo, Consolas, monospace;
}

.small {
  font-size: 12px;
}

.tabs {
  margin-top: 16px;
}

.log {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 12px;
  min-height: 240px;
  max-height: 420px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
  border-radius: 4px;
}

.tip {
  margin-bottom: 12px;
}

.help {
  color: #909399;
  font-size: 12px;
  margin-top: 8px;
}
</style>
