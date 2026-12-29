<template>
  <FormDialog
    v-model="visible"
    title="新增 Agent 服务器"
    :width="680"
    :submit="close"
    confirm-text="关闭"
    :show-cancel="false"
  >
    <el-alert
      type="warning"
      :closable="false"
      show-icon
      title="平台需要能访问目标机的 Agent 端口（默认 9781），请在防火墙 / 安全组 / SELinux 中放行。"
      class="tip"
    />
    <el-form label-width="100px">
      <el-form-item label="监听端口">
        <el-input-number v-model="port" :min="1" :max="65535" controls-position="right" />
        <span class="muted">安装后平台会回调 /healthz 验证端口可达</span>
      </el-form-item>
      <el-form-item label="注册码">
        <div class="code-row">
          <el-button type="primary" :loading="loading" @click="generate">
            {{ code ? '重新生成' : '生成注册码' }}
          </el-button>
          <span v-if="code" class="mono code-text">{{ code }}</span>
          <span v-else class="muted">一次性有效，默认 24 小时</span>
        </div>
      </el-form-item>
      <el-form-item label="安装命令">
        <pre v-if="code" class="code">{{ command }}</pre>
        <pre v-else class="code muted-code">生成注册码后这里会出现安装命令</pre>
        <el-button v-if="code" :icon="CopyDocument" @click="copy">复制命令</el-button>
      </el-form-item>
    </el-form>

    <div class="muted">
      到目标机执行上面的命令后，Agent 会自动注册；平台验证端口可达后，服务器列表出现该机器。
      注册生成的服务器默认是「运行节点」类型，还需要在服务器配置里补填实例安装目录才能部署。
    </div>
  </FormDialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { CopyDocument } from '@element-plus/icons-vue'
import FormDialog from '../../components/FormDialog.vue'
import { createRegisterCode } from '../../api/server'

const props = defineProps({ modelValue: { type: Boolean, required: true } })
const emit = defineEmits(['update:modelValue', 'saved'])

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})

const port = ref(9781)
const code = ref('')
const loading = ref(false)
const platformBase = window.location.origin

const command = computed(() => {
  if (!code.value) return ''
  return `curl -fsSL ${platformBase}/api/agent/v1/install.sh | sh -s -- `
    + `--server ${platformBase} --code ${code.value} --port ${port.value}`
})

watch(visible, (value) => {
  if (!value) {
    code.value = ''
    return
  }
  if (!code.value) {
    generate()
  }
})

async function generate() {
  loading.value = true
  try {
    code.value = await createRegisterCode()
    emit('saved')
  } finally {
    loading.value = false
  }
}

async function copy() {
  try {
    await navigator.clipboard.writeText(command.value)
    ElMessage.success('命令已复制')
  } catch {
    ElMessage.warning('浏览器不允许自动复制，请手动选中命令复制')
  }
}

async function close() {}
</script>

<style scoped>
.tip {
  margin-bottom: var(--od-space-4);
}

.code-row {
  display: flex;
  align-items: center;
  gap: var(--od-space-3);
}

.code-text {
  color: var(--od-text-primary);
}

.code {
  width: 100%;
  margin: 0 0 var(--od-space-2);
  padding: var(--od-space-3);
  border-radius: var(--od-radius-md);
  background: var(--od-bg-code);
  color: var(--od-text-code);
  font-family: var(--od-font-mono);
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}

.muted-code {
  background: var(--od-bg-subtle);
  color: var(--od-text-secondary);
  font-family: var(--od-font-mono);
}

.muted {
  color: var(--od-text-secondary);
  font-size: 12px;
}
</style>
