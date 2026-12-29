<template>
  <PageContainer :title="detail.serviceName ? `${detail.serviceName} · 端口 ${detail.port}` : '实例详情'">
    <template #extra>
      <el-button :icon="Back" @click="back">返回</el-button>
      <el-button v-if="detail.instStatus === 'RUNNING'" type="danger" :loading="busy" @click="act('stop')">停止</el-button>
      <el-button v-else type="primary" :loading="busy" @click="act('start')">启动</el-button>
      <el-button :loading="busy" @click="act('restart')">重启</el-button>
      <el-button type="warning" plain @click="openRollback">回滚</el-button>
    </template>

    <ContentCard v-loading="loading" class="section">
      <div class="status-line">
        <StatusTag :map="INSTANCE_STATUS" :value="detail.instStatus" />
        <span class="muted mono">{{ detail.serverName }}（{{ detail.hostIp }}）</span>
      </div>
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="服务编码">{{ detail.serviceCode || '-' }}</el-descriptions-item>
        <el-descriptions-item label="当前版本"><span class="mono">{{ detail.versionNo || '-' }}</span></el-descriptions-item>
        <el-descriptions-item label="进程号"><span class="mono">{{ detail.pid || '-' }}</span></el-descriptions-item>
        <el-descriptions-item label="进程内存">{{ detail.pidMemMb != null ? `${detail.pidMemMb} MB` : '-' }}</el-descriptions-item>
        <el-descriptions-item label="启动时间"><span class="mono">{{ detail.startTime || '-' }}</span></el-descriptions-item>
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
          <div class="tab-note">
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
          <div class="tab-note">
            <el-button :icon="Refresh" @click="loadLog">刷新</el-button>
            <el-button link type="primary" @click="downloadLog">下载完整日志</el-button>
          </div>
          <pre class="log mono">{{ logText || '暂无日志' }}</pre>
        </el-tab-pane>
      </el-tabs>
    </ContentCard>

    <FormDialog v-model="configVisible" title="编辑实例启动配置" :width="680" :submit="saveConfig">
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
    </FormDialog>

    <FormDialog
      v-model="rollbackVisible"
      title="回滚到历史版本"
      :width="520"
      :submit="doRollback"
      confirm-text="执行回滚"
      confirm-button-type="warning"
      :confirm-disabled="!rollbackVersionId"
    >
      <el-alert type="warning" :closable="false" show-icon class="tip"
                title="回滚会创建部署任务：停旧实例 → 换 jar → 启动 → 确认存活。" />
      <el-select v-model="rollbackVersionId" placeholder="选择要回滚到的版本" style="width: 100%">
        <el-option v-for="v in rollbackTargets" :key="v.id"
                   :label="`${v.displayVersion || v.versionNo}（上传于 ${v.uploadTime || '-'}）`" :value="v.id" />
      </el-select>
      <div v-if="!rollbackTargets.length" class="help">没有可回滚的历史版本。</div>
    </FormDialog>
  </PageContainer>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, Refresh } from '@element-plus/icons-vue'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import FormDialog from '../../components/FormDialog.vue'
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

const rollbackVisible = ref(false)
const rollbackTargets = ref([])
const rollbackVersionId = ref(null)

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
  } catch {
    configuredJdks.value = []
  }
}

async function saveConfig() {
  await updateInstanceConfig(instanceId, { ...configForm })
  ElMessage.success('已保存，重启后生效')
  await load()
}

async function openRollback() {
  rollbackVersionId.value = null
  rollbackVisible.value = true
  rollbackTargets.value = (await listRollbackTargets(instanceId)) || []
}

async function doRollback() {
  const taskId = await rollbackInstance(instanceId, rollbackVersionId.value)
  ElMessage.success('回滚任务已创建')
  router.push(`/deploy-tasks/${taskId}`)
}

onMounted(async () => {
  await load()
  await loadLog()
})
</script>

<style scoped>
.section {
  margin-bottom: var(--od-space-4);
}

.status-line {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
  margin-bottom: var(--od-space-3);
}

.tab-note {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
  margin-bottom: var(--od-space-3);
}

.tabs {
  margin-top: var(--od-space-4);
}

.muted {
  color: var(--od-text-secondary);
  font-size: 12px;
}

.small {
  font-size: 12px;
}

.log {
  min-height: 240px;
  max-height: 420px;
  padding: var(--od-space-3);
  overflow: auto;
  border-radius: var(--od-radius-md);
  background: var(--od-bg-code);
  color: var(--od-text-code);
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}

.tip {
  margin-bottom: var(--od-space-3);
}

.help {
  margin-top: var(--od-space-2);
  color: var(--od-text-secondary);
  font-size: 12px;
}
</style>
