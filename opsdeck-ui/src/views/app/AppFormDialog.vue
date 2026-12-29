<template>
  <FormDialog
    v-model="visible"
    :title="isEdit ? '编辑服务' : '新建服务'"
    :width="720"
    :submit="submit"
    :form-ref="formRef"
  >
    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="tip"
      title="启动命令支持占位符：{jdk} {jvm} {jar} {args} {port} {dir}。实例级可以覆盖这里的默认值。"
    />

    <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
      <el-form-item label="服务编码" prop="serviceCode">
        <el-input v-model="form.serviceCode" :disabled="isEdit" maxlength="64" placeholder="order-service" class="mono" />
        <div class="help">编码会作为服务器上的目录名，只能用小写字母、数字与中划线，创建后不可修改。</div>
      </el-form-item>
      <el-form-item label="服务名称" prop="serviceName">
        <el-input v-model="form.serviceName" maxlength="128" />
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
        <el-input v-model="form.envJson" type="textarea" :rows="3" class="mono" :placeholder="envPlaceholder" />
        <div class="help">JSON 对象，会写入实例的 .work/env.sh，启动前加载。</div>
      </el-form-item>
    </el-form>
  </FormDialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { createService, updateService } from '../../api/service'
import FormDialog from '../../components/FormDialog.vue'

const emit = defineEmits(['saved'])

const defaultCmd = '{jdk}/bin/java {jvm} -jar {jar} --server.port={port} {args}'
const envPlaceholder = '{"SPRING_PROFILES_ACTIVE":"prod"}'

const visible = ref(false)
const formRef = ref()
const currentId = ref(null)

const isEdit = computed(() => currentId.value != null)

const emptyForm = () => ({
  serviceCode: '',
  serviceName: '',
  startCmdTemplate: '',
  defaultJvmArgs: '',
  defaultProgArgs: '',
  envJson: ''
})

const form = reactive(emptyForm())

const rules = {
  serviceCode: [
    { required: true, message: '请输入服务编码', trigger: 'blur' },
    {
      pattern: /^[a-z0-9][a-z0-9-]{1,63}$/,
      message: '只能用小写字母、数字与中划线，长度 2~64，且不能以中划线开头',
      trigger: 'blur'
    }
  ],
  serviceName: [{ required: true, message: '请输入服务名称', trigger: 'blur' }]
}

function open(row) {
  reset()
  if (row) {
    currentId.value = row.id
    Object.assign(form, {
      serviceCode: row.serviceCode,
      serviceName: row.serviceName,
      startCmdTemplate: row.startCmdTemplate || '',
      defaultJvmArgs: row.defaultJvmArgs || '',
      defaultProgArgs: row.defaultProgArgs || '',
      envJson: row.envJson || ''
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
  if (isEdit.value) {
    await updateService(currentId.value, {
      serviceName: form.serviceName,
      startCmdTemplate: form.startCmdTemplate,
      defaultJvmArgs: form.defaultJvmArgs,
      defaultProgArgs: form.defaultProgArgs,
      envJson: form.envJson
    })
    ElMessage.success('已保存')
  } else {
    await createService({ ...form })
    ElMessage.success('已创建')
  }
  emit('saved')
}

defineExpose({ open })
</script>

<style scoped>
.tip {
  margin-bottom: var(--od-space-4);
}

.help {
  color: var(--od-text-secondary);
  font-size: 12px;
  line-height: 1.6;
}

.mono :deep(textarea),
.mono :deep(input) {
  font-family: var(--od-font-mono);
  font-size: 12px;
}

code {
  padding: 1px 4px;
  border-radius: 3px;
  background: var(--od-bg-subtle);
  font-family: var(--od-font-mono);
}
</style>
