<template>
  <el-dialog
    v-model="visible"
    :title="isEdit ? '编辑服务器' : '新增服务器'"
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
      title="Agent 模式的服务器不在这里新增：在目标服务器安装 Agent 并用注册码注册即可（里程碑 M2）。"
      class="tip"
    />

    <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
      <el-form-item label="名称" prop="serverName">
        <el-input v-model="form.serverName" maxlength="64" />
      </el-form-item>
      <el-form-item label="IP" prop="hostIp">
        <el-input v-model="form.hostIp" maxlength="64" />
      </el-form-item>
      <el-form-item label="认证方式" prop="accessType">
        <el-radio-group v-model="form.accessType" :disabled="isEdit">
          <el-radio value="SSH_PASSWORD">密码</el-radio>
          <el-radio value="SSH_KEY">私钥</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="SSH 端口" prop="sshPort">
        <el-input-number v-model="form.sshPort" :min="1" :max="65535" controls-position="right" />
      </el-form-item>
      <el-form-item label="SSH 用户名" prop="sshUser">
        <el-input v-model="form.sshUser" maxlength="64" />
      </el-form-item>

      <el-form-item v-if="form.accessType === 'SSH_PASSWORD'" label="密码" prop="authSecret">
        <el-input v-model="form.authSecret" type="password" show-password :placeholder="secretPlaceholder" />
      </el-form-item>
      <template v-else>
        <el-form-item label="私钥" prop="authSecret">
          <el-input v-model="form.authSecret" type="textarea" :rows="5" class="mono" :placeholder="secretPlaceholder" />
        </el-form-item>
        <el-form-item label="私钥口令" prop="keyPassphrase">
          <el-input v-model="form.keyPassphrase" type="password" show-password :placeholder="isEdit ? '留空表示不修改' : '私钥没有口令可留空'" />
        </el-form-item>
      </template>

      <el-form-item label="实例安装目录" prop="installRoot">
        <el-input v-model="form.installRoot" maxlength="255" placeholder="/data/apps" class="mono" />
        <div class="help">实例目录为「安装目录/服务编码/端口」，保存时平台会连接服务器检查该目录可写。</div>
      </el-form-item>
      <el-form-item label="分组" prop="groupName">
        <el-input v-model="form.groupName" maxlength="64" />
      </el-form-item>
      <el-form-item label="标签" prop="tags">
        <el-input v-model="form.tags" maxlength="255" placeholder="多个标签用逗号分隔" />
      </el-form-item>
      <el-form-item label="备注" prop="remark">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button :loading="testing" @click="test">测试连接</el-button>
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
  server: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue', 'saved'])

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})
const isEdit = computed(() => !!props.server)

const formRef = ref()
const saving = ref(false)
const testing = ref(false)

function emptyForm() {
  return {
    serverName: '',
    hostIp: '',
    accessType: 'SSH_PASSWORD',
    sshPort: 22,
    sshUser: 'root',
    authSecret: '',
    keyPassphrase: '',
    installRoot: '/data/apps',
    groupName: '',
    tags: '',
    remark: ''
  }
}

const form = reactive(emptyForm())

const rules = {
  serverName: [{ required: true, message: '请输入服务器名称', trigger: 'blur' }],
  hostIp: [{ required: true, message: '请输入 IP 或主机名', trigger: 'blur' }],
  accessType: [{ required: true, message: '请选择认证方式', trigger: 'change' }],
  sshPort: [{ required: true, message: '请输入 SSH 端口', trigger: 'blur' }],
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
  ]
}

const secretPlaceholder = computed(() => {
  if (isEdit.value) return '留空表示不修改'
  return form.accessType === 'SSH_KEY' ? '粘贴 PEM 格式私钥' : '请输入密码'
})

// 打开时用传入的服务器填充（编辑）或清空（新增）。凭证不回显，所以 authSecret 始终为空
watch(visible, (value) => {
  if (!value) return
  Object.assign(form, emptyForm())
  if (props.server) {
    Object.assign(form, {
      serverName: props.server.serverName,
      hostIp: props.server.hostIp,
      accessType: props.server.accessType,
      installRoot: props.server.installRoot || '/data/apps',
      groupName: props.server.groupName || '',
      tags: props.server.tags || '',
      remark: props.server.remark || ''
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
      sshPort: form.sshPort,
      sshUser: form.sshUser,
      accessType: form.accessType,
      // 口令不出浏览器明文：先用平台下发的 SM2 公钥加密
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
    const body = { ...form }
    // 凭证提交前用 SM2 公钥加密；留空的凭证不提交，后端据此判断「不修改」
    if (body.authSecret) {
      body.authSecret = await encryptSecret(body.authSecret)
    } else {
      delete body.authSecret
    }
    if (body.keyPassphrase) {
      body.keyPassphrase = await encryptSecret(body.keyPassphrase)
    } else {
      delete body.keyPassphrase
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
</style>
