<template>
  <el-dialog
    v-model="visible"
    :title="dialogTitle"
    width="640px"
    :close-on-click-modal="false"
    @closed="reset"
  >
    <el-alert
      v-if="isEdit"
      type="info"
      :closable="false"
      show-icon
      title="密码或私钥留空表示不修改；接入方式创建后不可更改。"
      class="tip"
    />
    <el-alert
      v-else
      type="info"
      :closable="false"
      show-icon
      title="Agent 模式的服务器不在这里新增：在「服务器」页点「新增 Agent」生成注册码并安装。"
      class="tip"
    />

    <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
      <el-form-item v-if="isEdit" label="服务器类型" prop="serverType">
        <el-radio-group v-model="form.serverType" :disabled="isAgentServer">
          <el-radio value="APP">运行节点</el-radio>
          <el-radio value="REPO">制品库</el-radio>
        </el-radio-group>
        <div class="help">制品库只存 jar 制品，不承载实例；全局只能有一台。</div>
      </el-form-item>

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

      <el-form-item v-if="form.serverType === 'APP'" label="实例安装目录" prop="installRoot">
        <el-input v-model="form.installRoot" maxlength="255" placeholder="/data/services" class="mono" />
        <div class="help">实例目录为「安装目录/服务编码/端口」，保存时平台会连接服务器检查该目录可写。</div>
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

    <template #footer>
      <el-button v-if="!isAgentServer" :loading="testing" @click="test">测试连接</el-button>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { createServer, testConnection, updateServer } from '../../api/server'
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

const formRef = ref()
const saving = ref(false)
const testing = ref(false)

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
    installRoot: '/data/services',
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
  installRoot: [
    { required: true, message: '请输入实例安装目录', trigger: 'blur' },
    { pattern: /^\/[A-Za-z0-9._/-]*$/, message: '必须是绝对路径，只能包含字母、数字和 / . - _', trigger: 'blur' }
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
  Object.assign(form, emptyForm())
  if (props.server) {
    Object.assign(form, {
      serverName: props.server.serverName,
      hostIp: props.server.hostIp,
      serverType: props.server.serverType || 'APP',
      accessType: props.server.accessType,
      accessPort: props.server.accessPort,
      sshUser: props.server.sshUser || 'root',
      installRoot: props.server.installRoot || '/data/services',
      servicePortStart: props.server.servicePortStart ?? 20000,
      servicePortEnd: props.server.servicePortEnd ?? 29999,
      repoRoot: props.server.repoRoot || '/data/opsdeck-repo'
    })
  }
})

/** 测试连接只做校验与认证，不保存。编辑时凭证不回显，所以必须重新输入密码或私钥才能测试 */
async function test() {
  if (!form.hostIp || !form.sshUser) {
    ElMessage.warning('请先填写 IP 和用户名')
    return
  }
  if (!form.authSecret) {
    ElMessage.warning(isEdit.value ? '编辑时测试连接需要重新输入密码或私钥' : '请先填写密码或私钥')
    return
  }
  testing.value = true
  try {
    const body = {
      hostIp: form.hostIp,
      accessPort: form.accessPort,
      sshUser: form.sshUser,
      accessType: form.accessType,
      authSecret: await encryptSecret(form.authSecret)
    }
    if (form.keyPassphrase) body.keyPassphrase = await encryptSecret(form.keyPassphrase)
    await testConnection(body)
    ElMessage.success('连接成功')
  } catch (e) {
    // 错误提示由请求拦截器统一弹出
  } finally {
    testing.value = false
  }
}

async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    const body = {
      serverName: form.serverName,
      hostIp: form.hostIp,
      serverType: form.serverType,
      accessType: form.accessType,
      accessPort: form.accessPort,
      sshUser: form.sshUser,
      authSecret: form.authSecret ? await encryptSecret(form.authSecret) : undefined,
      keyPassphrase: form.keyPassphrase ? await encryptSecret(form.keyPassphrase) : undefined,
      installRoot: form.serverType === 'APP' ? form.installRoot : undefined,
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
    visible.value = false
    emit('saved')
  } catch (e) {
    // 校验失败或接口报错都不关闭弹窗，便于修改后重试
  } finally {
    saving.value = false
  }
}

function reset() {
  formRef.value?.clearValidate()
}
</script>

<style scoped>
.tip {
  margin-bottom: 16px;
}

.help {
  color: #909399;
  font-size: 12px;
  line-height: 18px;
}

.port-pool {
  display: flex;
  align-items: center;
  gap: 8px;
}

.range-sep {
  color: #909399;
}
</style>
