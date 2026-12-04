<template>
  <el-dialog
    v-model="visible"
    :title="isEdit ? '编辑服务' : '新建服务'"
    width="720px"
    :close-on-click-modal="false"
    @closed="reset"
  >
    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="tip"
      title="启动命令支持占位符：{jdk} {jvm} {jar} {args} {port} {dir}。实例级可以覆盖这里的默认值。"
    />

    <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
      <el-form-item label="服务编码" prop="appCode">
        <el-input v-model="form.appCode" :disabled="isEdit" maxlength="64" placeholder="order-service" class="mono" />
        <div class="help">编码会作为服务器上的目录名，只能用小写字母、数字与中划线，创建后不可修改。</div>
      </el-form-item>
      <el-form-item label="服务名称" prop="appName">
        <el-input v-model="form.appName" maxlength="128" />
      </el-form-item>
      <el-form-item label="分组">
        <el-input v-model="form.groupName" maxlength="64" style="width: 240px" placeholder="交易 / 网关 …" />
        <span class="inline-help">默认端口</span>
        <el-input-number v-model="form.defaultPort" :min="1" :max="65535" controls-position="right" />
      </el-form-item>
      <el-form-item label="描述">
        <el-input v-model="form.description" type="textarea" :rows="2" maxlength="500" show-word-limit />
      </el-form-item>

      <el-divider content-position="left">默认启动配置</el-divider>

      <el-form-item label="启动命令">
        <el-input v-model="form.startCmdTemplate" type="textarea" :rows="2" class="mono" :placeholder="defaultCmd" />
        <div class="help">留空使用平台默认：<code>{{ defaultCmd }}</code></div>
      </el-form-item>
      <el-form-item label="JVM 参数">
        <el-input v-model="form.defaultJvmArgs" type="textarea" :rows="2" class="mono" placeholder="-Xms512m -Xmx512m" />
      </el-form-item>
      <el-form-item label="程序参数">
        <el-input v-model="form.defaultProgArgs" type="textarea" :rows="2" class="mono" placeholder="--spring.profiles.active=prod" />
      </el-form-item>
      <el-form-item label="环境变量">
        <el-input v-model="form.envJson" type="textarea" :rows="3" class="mono" placeholder='{"SPRING_PROFILES_ACTIVE":"prod"}' />
        <div class="help">JSON 对象，会写入实例的 .work/env.sh，启动前加载。</div>
      </el-form-item>
      <el-form-item label="标签">
        <el-input v-model="form.tags" maxlength="255" placeholder="核心,订单" />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { createService, updateService } from '../../api/service'

const emit = defineEmits(['saved'])

const defaultCmd = '{jdk}/bin/java {jvm} -jar {jar} --server.port={port} {args}'

const visible = ref(false)
const saving = ref(false)
const formRef = ref()
const currentId = ref(null)

const isEdit = computed(() => currentId.value != null)

const emptyForm = () => ({
  appCode: '',
  appName: '',
  description: '',
  groupName: '',
  defaultPort: 8080,
  startCmdTemplate: '',
  defaultJvmArgs: '',
  defaultProgArgs: '',
  envJson: '',
  tags: ''
})

const form = reactive(emptyForm())

const rules = {
  appCode: [
    { required: true, message: '请输入服务编码', trigger: 'blur' },
    {
      pattern: /^[a-z0-9][a-z0-9-]{1,63}$/,
      message: '只能用小写字母、数字与中划线，长度 2~64，且不能以中划线开头',
      trigger: 'blur'
    }
  ],
  appName: [{ required: true, message: '请输入服务名称', trigger: 'blur' }]
}

function open(row) {
  reset()
  if (row) {
    currentId.value = row.id
    Object.assign(form, {
      appCode: row.appCode,
      appName: row.appName,
      description: row.description || '',
      groupName: row.groupName || '',
      defaultPort: row.defaultPort || 8080,
      startCmdTemplate: row.startCmdTemplate || '',
      defaultJvmArgs: row.defaultJvmArgs || '',
      defaultProgArgs: row.defaultProgArgs || '',
      envJson: row.envJson || '',
      tags: row.tags || ''
    })
  }
  visible.value = true
}

function reset() {
  currentId.value = null
  Object.assign(form, emptyForm())
  formRef.value?.clearValidate()
}

async function submit() {
  const ok = await formRef.value.validate().catch(() => false)
  if (!ok) return
  saving.value = true
  try {
    if (isEdit.value) {
      const { appCode, ...body } = form
      await updateService(currentId.value, body)
      ElMessage.success('已保存')
    } else {
      await createService({ ...form })
      ElMessage.success('已创建')
    }
    visible.value = false
    emit('saved')
  } finally {
    saving.value = false
  }
}

defineExpose({ open })
</script>

<style scoped>
.tip {
  margin-bottom: 16px;
}

.help {
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}

.inline-help {
  margin: 0 8px 0 24px;
  color: #606266;
}

.mono :deep(textarea),
.mono :deep(input) {
  font-family: Menlo, Consolas, monospace;
  font-size: 12px;
}

code {
  background: #f5f7fa;
  padding: 1px 4px;
  border-radius: 3px;
}
</style>
