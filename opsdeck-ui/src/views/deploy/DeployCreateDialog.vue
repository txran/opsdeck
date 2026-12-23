<template>
  <el-dialog
    v-model="visible"
    title="新建部署"
    width="900px"
    :close-on-click-modal="false"
    @closed="reset"
  >
    <el-form label-width="96px">
      <el-form-item label="服务" required>
        <el-select v-model="form.serviceId" filterable placeholder="选择服务" style="width: 320px" @change="onServiceChange">
          <el-option v-for="app in apps" :key="app.id" :label="`${app.serviceName}（${app.serviceCode}）`" :value="app.id" />
        </el-select>
      </el-form-item>

      <el-form-item label="版本" required>
        <el-select v-model="form.versionId" placeholder="选择要部署的版本" style="width: 420px" :disabled="!form.serviceId">
          <el-option
            v-for="v in versions"
            :key="v.id"
            :label="`${v.displayVersion || v.versionNo}${v.enabled ? '' : '（已禁用）'} · ${humanSize(v.fileSize)}`"
            :value="v.id"
            :disabled="!v.enabled"
          />
        </el-select>
        <div v-if="form.serviceId && !versions.length" class="help">
          该服务还没有可用版本，请先到服务详情页上传 jar。
        </div>
      </el-form-item>

      <el-form-item label="部署目标">
        <el-radio-group v-model="mode" @change="onModeChange">
          <el-radio-button value="instance">部署到已有实例</el-radio-button>
          <el-radio-button value="server">在服务器上新建实例</el-radio-button>
        </el-radio-group>
      </el-form-item>
    </el-form>

    <!-- 已有实例 -->
    <el-table
      v-if="mode === 'instance'"
      :data="instances"
      border
      size="small"
      max-height="280"
      @selection-change="(val) => (selectedInstances = val)"
    >
      <el-table-column type="selection" width="46" />
      <el-table-column label="服务器" min-width="150">
        <template #default="{ row }">
          {{ row.serverName }}
          <div class="sub mono">{{ row.hostIp }}</div>
        </template>
      </el-table-column>
      <el-table-column label="端口" width="90">
        <template #default="{ row }"><span class="mono">{{ row.port }}</span></template>
      </el-table-column>
      <el-table-column label="当前版本" width="110">
        <template #default="{ row }"><span class="mono">{{ row.versionNo || '-' }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <StatusTag :map="INSTANCE_STATUS" :value="row.instStatus" />
        </template>
      </el-table-column>
    </el-table>

    <!-- 服务器 -->
    <el-table
      v-else
      :data="servers"
      border
      size="small"
      max-height="280"
      @selection-change="(val) => (selectedServers = val)"
    >
      <el-table-column type="selection" width="46" />
      <el-table-column label="服务器" min-width="160">
        <template #default="{ row }">
          {{ row.serverName }}
          <div class="sub mono">{{ row.hostIp }}</div>
        </template>
      </el-table-column>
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
      <el-table-column label="安装目录" min-width="200">
        <template #default="{ row }">
          <span v-if="row.installRootConfigured" class="mono">{{ row.installRoot }}</span>
          <el-tag v-else type="warning" disable-transitions>待配置</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="分配端口" width="110">
        <template #default="{ row }">
          <span v-if="portOf(row) != null" class="mono">{{ portOf(row) }}</span>
          <el-tooltip v-else :content="portErrorOf(row) || '端口分配中'" placement="top">
            <span class="port-error">{{ portErrorOf(row) || '分配中…' }}</span>
          </el-tooltip>
        </template>
      </el-table-column>
    </el-table>
    <div v-if="mode === 'server'" class="help">
      端口由平台按目标服务器的服务端口池统一分配，避免同机多服务、多实例冲突。
    </div>

    <el-collapse class="override">
      <el-collapse-item title="覆盖启动参数（可选，留空沿用服务默认值）" name="override">
        <el-form label-width="96px">
          <el-form-item label="JVM 参数">
            <el-input v-model="override.jvmArgs" class="mono" placeholder="-Xms512m -Xmx512m" />
          </el-form-item>
          <el-form-item label="程序参数">
            <el-input v-model="override.progArgs" class="mono" placeholder="--spring.profiles.active=prod" />
          </el-form-item>
          <el-form-item label="JDK 路径">
            <el-input v-model="override.jdkPath" class="mono" placeholder="留空使用服务器默认 JDK" />
            <div class="help">必须是该服务器上已扫描到的 java 可执行文件路径。</div>
          </el-form-item>
        </el-form>
      </el-collapse-item>
    </el-collapse>

    <!-- 预检结果 -->
    <div v-if="precheckResult" class="precheck">
      <el-alert
        :type="precheckResult.passed ? 'success' : 'error'"
        :closable="false"
        show-icon
        :title="precheckResult.passed ? '预检通过，可以提交部署' : '预检未通过，请先处理下面的问题'"
      />
      <el-table :data="precheckResult.items" border size="small" class="precheck-table">
        <el-table-column prop="serverName" label="服务器" min-width="140" />
        <el-table-column prop="port" label="端口" width="80" />
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag :type="row.ok ? 'success' : 'danger'" disable-transitions>{{ row.ok ? '通过' : '不通过' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="说明" min-width="320">
          <template #default="{ row }">
            <div v-for="(e, i) in row.errors" :key="`e${i}`" class="error-line">{{ e }}</div>
            <div v-for="(w, i) in row.warnings" :key="`w${i}`" class="warn-line">{{ w }}</div>
            <span v-if="!row.errors?.length && !row.warnings?.length" class="muted">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button :loading="checking" @click="doPrecheck">预检</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">提交部署</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import StatusTag from '../../components/StatusTag.vue'
import { ACCESS_TYPE, INSTANCE_STATUS, ONLINE_STATUS } from '../../constants/status'
import { listVersions } from '../../api/version'
import { pageInstances } from '../../api/instance'
import { pageServers } from '../../api/server'
import { allocateDeployPorts, createDeploy, precheckDeploy } from '../../api/deploy'

const props = defineProps({
  apps: { type: Array, default: () => [] }
})
const emit = defineEmits(['created'])

const visible = ref(false)
const mode = ref('instance')
const versions = ref([])
const instances = ref([])
const servers = ref([])
const portAllocations = ref({})
const selectedInstances = ref([])
const selectedServers = ref([])
const checking = ref(false)
const submitting = ref(false)
const precheckResult = ref(null)

const form = reactive({ serviceId: null, versionId: null })
const override = reactive({ jvmArgs: '', progArgs: '', jdkPath: '' })

const selectedCount = computed(() =>
  mode.value === 'instance' ? selectedInstances.value.length : selectedServers.value.length
)

function humanSize(bytes) {
  if (!bytes) return '-'
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)}KB`
  return `${(bytes / 1024 / 1024).toFixed(1)}MB`
}

async function open(serviceId, versionId = null) {
  reset()
  visible.value = true
  if (serviceId) {
    form.serviceId = serviceId
    await onServiceChange(serviceId)
    if (versionId) form.versionId = versionId
  }
  await loadServers()
}

function reset() {
  form.serviceId = null
  form.versionId = null
  mode.value = 'instance'
  versions.value = []
  instances.value = []
  portAllocations.value = {}
  selectedInstances.value = []
  selectedServers.value = []
  precheckResult.value = null
  override.jvmArgs = ''
  override.progArgs = ''
  override.jdkPath = ''
}

async function onServiceChange(serviceId) {
  form.versionId = null
  precheckResult.value = null
  versions.value = (await listVersions(serviceId)) || []
  const data = await pageInstances({ pageNum: 1, pageSize: 200, serviceId })
  instances.value = data.list || []
}

async function loadServers() {
  const data = await pageServers({ pageNum: 1, pageSize: 200 })
  servers.value = (data.list || []).filter((s) => s.serverType === 'APP' && s.installRootConfigured)
  if (!servers.value.length) return
  const allocation = await allocateDeployPorts(servers.value.map((s) => s.id))
  const map = {}
  ;(allocation?.items || []).forEach((item) => {
    map[String(item.serverId)] = item
  })
  portAllocations.value = map
}

function portOf(server) {
  return portAllocations.value[String(server.id)]?.port ?? null
}

function portErrorOf(server) {
  return portAllocations.value[String(server.id)]?.error || ''
}

function onModeChange() {
  precheckResult.value = null
}

/** 把当前选择转成后端需要的 items */
function buildItems() {
  const extra = {}
  if (override.jvmArgs) extra.jvmArgs = override.jvmArgs
  if (override.progArgs) extra.progArgs = override.progArgs
  if (override.jdkPath) extra.jdkPath = override.jdkPath
  if (mode.value === 'instance') {
    return selectedInstances.value.map((row) => ({ instanceId: row.id, port: row.port, ...extra }))
  }
  return selectedServers.value.map((row) => ({ serverId: row.id, port: portOf(row), ...extra }))
}

function validate() {
  if (!form.serviceId) {
    ElMessage.warning('请选择服务')
    return false
  }
  if (!form.versionId) {
    ElMessage.warning('请选择版本')
    return false
  }
  if (!selectedCount.value) {
    ElMessage.warning(mode.value === 'instance' ? '请选择要部署的实例' : '请选择目标服务器')
    return false
  }
  if (mode.value === 'server') {
    const invalid = selectedServers.value.find((row) => portOf(row) == null)
    if (invalid) {
      ElMessage.warning(portErrorOf(invalid)
        ? `服务器「${invalid.serverName}」无法分配端口：${portErrorOf(invalid)}`
        : `服务器「${invalid.serverName}」尚未分配端口，请稍后重试`)
      return false
    }
  }
  return true
}

async function doPrecheck() {
  if (!validate()) return
  checking.value = true
  try {
    precheckResult.value = await precheckDeploy({
      serviceId: form.serviceId,
      versionId: form.versionId,
      items: buildItems()
    })
    if (precheckResult.value.passed) {
      ElMessage.success('预检通过')
    }
  } finally {
    checking.value = false
  }
}

async function submit() {
  if (!validate()) return
  if (precheckResult.value && !precheckResult.value.passed) {
    ElMessage.warning('预检未通过，请先处理问题或调整目标')
    return
  }
  submitting.value = true
  try {
    const taskId = await createDeploy({
      serviceId: form.serviceId,
      versionId: form.versionId,
      items: buildItems()
    })
    ElMessage.success('部署任务已创建')
    visible.value = false
    emit('created', taskId)
  } finally {
    submitting.value = false
  }
}

defineExpose({ open })
</script>

<style scoped>
.sub {
  color: #909399;
  font-size: 12px;
}

.port-error {
  color: #f56c6c;
  font-size: 12px;
}

.help {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}

.mono :deep(input) {
  font-family: Menlo, Consolas, monospace;
  font-size: 12px;
}

.override {
  margin-top: 12px;
}

.precheck {
  margin-top: 12px;
}

.precheck-table {
  margin-top: 8px;
}

.error-line {
  color: #f56c6c;
  font-size: 12px;
}

.warn-line {
  color: #e6a23c;
  font-size: 12px;
}

.muted {
  color: #c0c4cc;
}
</style>
