<template>
  <FormDialog
    v-model="visible"
    :title="dialogTitle"
    :width="640"
    :submit="submitDialog"
    :form-ref="isAgentMode ? null : formRef"
    :confirm-text="isAgentMode ? '关闭' : '确定'"
    :show-cancel="!isAgentMode"
  >
    <template v-if="!isEdit && form.serverType === 'APP'">
      <el-tabs v-model="createMode" class="mode-tabs">
        <el-tab-pane label="SSH 模式" name="ssh" />
        <el-tab-pane label="Agent 模式" name="agent" />
      </el-tabs>
    </template>

    <el-alert
      v-if="isEdit"
      type="info"
      :closable="false"
      show-icon
      title="密码或私钥留空表示不修改；连接信息未改动时测试连接直接使用已保存的凭证。"
      class="tip"
    />

    <AgentRegisterPanel v-if="isAgentMode" :active="isAgentMode" @generated="emit('saved')" />

    <el-form v-else ref="formRef" :model="form" :rules="rules" label-width="120px">
      <el-form-item label="名称" prop="serverName">
        <el-input v-model="form.serverName" maxlength="64" />
      </el-form-item>
      <el-form-item label="IP" prop="hostIp">
        <el-input v-model="form.hostIp" maxlength="64" />
      </el-form-item>
      <el-form-item v-if="!isAgentServer" label="认证方式" prop="accessType">
        <el-radio-group v-model="form.accessType" :disabled="isEdit" @change="onAccessTypeChange">
          <el-radio value="SSH_PASSWORD">密码</el-radio>
          <el-radio value="SSH_KEY">私钥</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item :label="portLabel" prop="accessPort">
        <el-input-number v-model="form.accessPort" :min="1" :max="65535" controls-position="right" />
      </el-form-item>
      <el-form-item v-if="!isAgentServer" label="SSH 用户名" prop="sshUser">
        <el-input v-model="form.sshUser" maxlength="64" />
      </el-form-item>

      <template v-if="!isAgentServer">
        <el-form-item v-if="form.accessType === 'SSH_PASSWORD'" label="密码" prop="authSecret">
          <el-input v-model="form.authSecret" type="password" show-password :placeholder="secretPlaceholder" />
        </el-form-item>
        <template v-else>
          <el-form-item label="私钥" prop="authSecret">
            <el-input v-model="form.authSecret" type="textarea" :rows="5" class="mono" :placeholder="secretPlaceholder" />
          </el-form-item>
          <el-form-item label="私钥口令" prop="keyPassphrase">
            <el-input v-model="form.keyPassphrase" type="password" show-password
                      :placeholder="isEdit ? '留空表示不修改' : '私钥没有口令可留空'" />
          </el-form-item>
        </template>
      </template>

      <el-form-item v-if="form.serverType === 'APP'" label="实例安装目录">
        <div class="install-root-row">
          <span class="mono install-root-path">{{ installRootDisplay }}</span>
          <el-tooltip :disabled="connectionVerified" content="请先测试连接通过" placement="top">
            <span>
              <el-button link type="primary" :disabled="!connectionVerified" @click="openBrowser">
                修改
              </el-button>
            </span>
          </el-tooltip>
        </div>
        <div class="help">
          默认使用服务器登录用户的 ~/.opsdeck；测试连接通过后可浏览主目录、新建文件夹并选择其他目录。实例目录为「安装目录/服务编码/端口」。
        </div>
      </el-form-item>
      <el-form-item v-if="form.serverType === 'APP'" label="服务端口池" prop="servicePortEnd">
        <div class="port-pool">
          <el-input-number v-model="form.servicePortStart" :min="1024" :max="65535" controls-position="right" />
          <span class="range-sep">~</span>
          <el-input-number v-model="form.servicePortEnd" :min="1024" :max="65535" controls-position="right" />
        </div>
        <div class="help">部署新实例时平台在此范围内自动分配端口，同一台服务器上的实例不会重复占用端口。</div>
      </el-form-item>
      <el-form-item v-else label="制品库存放根目录" prop="repoRoot">
        <el-input v-model="form.repoRoot" maxlength="255" placeholder="/data/opsdeck-repo" class="mono" />
        <div class="help">jar 会以「服务编码/服务编码-版本号-小版本号.jar」落在该目录下。</div>
      </el-form-item>
    </el-form>

    <template #footer-extra>
      <el-button v-if="!isAgentMode" :loading="testing" @click="test">测试连接</el-button>
    </template>

    <ServerDirBrowserDialog
      v-model="browserVisible"
      :connection="verifiedConnection"
      :initial-path="browserInitialPath"
      @select="onSelectDir"
    />
  </FormDialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { createServer, testConnection, updateServer } from '../../api/server'
import FormDialog from '../../components/FormDialog.vue'
import AgentRegisterPanel from './AgentRegisterPanel.vue'
import ServerDirBrowserDialog from './ServerDirBrowserDialog.vue'
import { encryptSecret } from '../../utils/sm2'

const props = defineProps({
  modelValue: { type: Boolean, required: true },
  server: { type: Object, default: null },
  initialType: { type: String, default: 'APP' }
})
const emit = defineEmits(['update:modelValue', 'saved'])

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})
const isEdit = computed(() => !!props.server)
const isAgentServer = computed(() => props.server?.accessType === 'AGENT')
const portLabel = computed(() => isAgentServer.value ? 'Agent 端口' : 'SSH 端口')
const createMode = ref('ssh')
const isAgentMode = computed(() => !isEdit.value && form.serverType === 'APP' && createMode.value === 'agent')
const installRootDisplay = computed(() => form.installRoot || '~/.opsdeck')
const browserInitialPath = computed(() => form.installRoot && form.installRoot.startsWith('/') ? form.installRoot : null)

const formRef = ref()
const testing = ref(false)
const connectionVerified = ref(false)
const verifiedConnection = ref(null)
const browserVisible = ref(false)

function emptyForm() {
  return {
    serverName: '',
    hostIp: '',
    serverType: props.initialType || 'APP',
    accessType: 'SSH_PASSWORD',
    accessPort: 22,
    sshUser: 'root',
    authSecret: '',
    keyPassphrase: '',
    installRoot: '',
    servicePortStart: 20000,
    servicePortEnd: 29999,
    repoRoot: '/data/opsdeck-repo'
  }
}

const form = reactive(emptyForm())

const dialogTitle = computed(() => {
  const typeLabel = form.serverType === 'REPO' ? '制品库' : '服务器'
  return `${isEdit.value ? '编辑' : '新增'}${typeLabel}`
})

const rules = {
  serverName: [{ required: true, message: '请输入服务器名称', trigger: 'blur' }],
  hostIp: [{ required: true, message: '请输入 IP 或主机名', trigger: 'blur' }],
  serverType: [{ required: true, message: '请选择服务器类型', trigger: 'change' }],
  accessType: [{ required: true, message: '请选择认证方式', trigger: 'change' }],
  accessPort: [{ required: true, message: '请输入接入端口', trigger: 'blur' }],
  sshUser: [
    { required: true, message: '请输入 SSH 用户名', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9._-]+$/, message: '只能包含字母、数字和 . _ -', trigger: 'blur' }
  ],
  authSecret: [
    {
      validator: (rule, value, callback) => {
        if (!isEdit.value && !value) {
          callback(new Error(form.accessType === 'SSH_KEY' ? '请粘贴私钥内容' : '请输入密码'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  servicePortEnd: [
    {
      validator: (rule, value, callback) => {
        const { servicePortStart, servicePortEnd } = form
        if (servicePortStart == null || servicePortEnd == null) {
          callback(new Error('请填写服务端口池起止端口'))
          return
        }
        if (servicePortStart < 1024 || servicePortEnd > 65535 || servicePortStart > servicePortEnd) {
          callback(new Error('服务端口池必须在 1024 到 65535 之间，且起始端口不能大于结束端口'))
          return
        }
        callback()
      },
      trigger: ['blur', 'change']
    }
  ],
  repoRoot: [
    { required: true, message: '请输入制品库存放根目录', trigger: 'blur' },
    { pattern: /^\/[A-Za-z0-9._/-]*$/, message: '必须是绝对路径，只能包含字母、数字和 / . - _', trigger: 'blur' }
  ]
}

const secretPlaceholder = computed(() => {
  if (isEdit.value) return '留空表示不修改'
  return form.accessType === 'SSH_KEY' ? '粘贴 PEM 格式私钥' : '请输入密码'
})

function onAccessTypeChange() {
  form.accessPort = 22
  ElMessage.info('接入端口已重置为 22，请确认')
}

watch(visible, (value) => {
  if (!value) return
  createMode.value = 'ssh'
  connectionVerified.value = false
  verifiedConnection.value = null
  browserVisible.value = false
  Object.assign(form, emptyForm())
  if (props.server) {
    Object.assign(form, {
      serverName: props.server.serverName,
      hostIp: props.server.hostIp,
      serverType: props.server.serverType || 'APP',
      accessType: props.server.accessType,
      accessPort: props.server.accessPort,
      sshUser: props.server.sshUser || 'root',
      installRoot: props.server.installRoot || '',
      servicePortStart: props.server.servicePortStart ?? 20000,
      servicePortEnd: props.server.servicePortEnd ?? 29999,
      repoRoot: props.server.repoRoot || '/data/opsdeck-repo'
    })
  }
})

// 连接信息变化后需要重新测试连接，才能再次修改安装目录
watch(
  () => [form.hostIp, form.accessPort, form.sshUser, form.accessType, form.authSecret, form.keyPassphrase],
  () => {
    connectionVerified.value = false
    verifiedConnection.value = null
  }
)

/** 编辑时连接目标（IP、端口、用户名）与保存值一致，才能复用已保存的凭证测试连接 */
function connectionTargetUnchanged() {
  if (!isEdit.value || !props.server) return false
  return form.hostIp === props.server.hostIp
    && form.accessPort === props.server.accessPort
    && form.sshUser === (props.server.sshUser || 'root')
}

/** 测试连接只做校验与认证，不保存。编辑且未改连接信息时复用已保存凭证，无需重输密码 */
async function test() {
  if (!isAgentServer.value) {
    if (!form.hostIp || !form.sshUser) {
      ElMessage.warning('请先填写 IP 和用户名')
      return
    }
    if (!form.authSecret && !connectionTargetUnchanged()) {
      ElMessage.warning(isEdit.value ? '连接信息已改动，测试连接需要重新输入密码或私钥' : '请先填写密码或私钥')
      return
    }
  }
  testing.value = true
  try {
    let body
    if (isAgentServer.value) {
      body = { serverId: props.server.id }
    } else if (isEdit.value && !form.authSecret && connectionTargetUnchanged()) {
      body = { serverId: props.server.id }
    } else {
      body = {
        hostIp: form.hostIp,
        accessPort: form.accessPort,
        sshUser: form.sshUser,
        accessType: form.accessType,
        authSecret: await encryptSecret(form.authSecret)
      }
      if (form.keyPassphrase) body.keyPassphrase = await encryptSecret(form.keyPassphrase)
    }
    await testConnection(body)
    verifiedConnection.value = body
    connectionVerified.value = true
    ElMessage.success('连接成功')
    return true
  } catch {
    // 错误提示由请求拦截器统一弹出
    return false
  } finally {
    testing.value = false
  }
}

function openBrowser() {
  if (!connectionVerified.value || !verifiedConnection.value) return
  browserVisible.value = true
}

function onSelectDir(path) {
  form.installRoot = path
  ElMessage.success('已选择实例安装目录')
}

async function submitDialog() {
  if (isAgentMode.value) return
  await save()
}

async function save() {
  const body = {
    serverName: form.serverName,
    hostIp: form.hostIp,
    serverType: form.serverType,
    accessType: form.accessType,
    accessPort: form.accessPort,
    sshUser: form.sshUser,
    authSecret: form.authSecret ? await encryptSecret(form.authSecret) : undefined,
    keyPassphrase: form.keyPassphrase ? await encryptSecret(form.keyPassphrase) : undefined,
    installRoot: form.serverType === 'APP' && form.installRoot ? form.installRoot : undefined,
    servicePortStart: form.serverType === 'APP' ? form.servicePortStart : undefined,
    servicePortEnd: form.serverType === 'APP' ? form.servicePortEnd : undefined,
    repoRoot: form.serverType === 'REPO' ? form.repoRoot : undefined
  }
  if (isEdit.value) {
    await updateServer(props.server.id, body)
  } else {
    await createServer(body)
  }
  ElMessage.success('已保存')
  emit('saved')
}
</script>

<style scoped>
.mode-tabs {
  margin-bottom: var(--od-space-4);
}

.mode-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.tip {
  margin-bottom: var(--od-space-4);
}

.help {
  color: var(--od-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.install-root-row {
  display: flex;
  align-items: center;
  gap: var(--od-space-3);
}

.install-root-path {
  word-break: break-all;
}

.port-pool {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
}

.range-sep {
  color: var(--od-text-secondary);
}
</style>
