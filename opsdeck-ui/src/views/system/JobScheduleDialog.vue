<template>
  <FormDialog
    v-model="visible"
    title="编辑频率"
    width="md"
    :submit="save"
    :form-ref="formRef"
    @submitted="emit('submitted')"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
      <el-form-item label="任务">
        <span>{{ job?.jobName }}</span>
      </el-form-item>

      <el-form-item v-if="isInterval" label="间隔（秒）" prop="interval">
        <el-input-number
          v-model="form.interval"
          :min="job?.minSeconds ?? 1"
          :max="job?.maxSeconds ?? 3600"
          :disabled="!job"
          controls-position="right"
        />
        <div class="hint">允许 {{ job?.minSeconds }}~{{ job?.maxSeconds }} 秒</div>
      </el-form-item>

      <el-form-item v-else label="CRON 表达式" prop="scheduleExpr">
        <el-input v-model="form.scheduleExpr" placeholder="0 15 3 * * ?" class="cron-input" />
        <div class="hint">Spring 6 段 cron 表达式，相邻两次触发间隔不能小于 60 秒</div>
      </el-form-item>

      <div v-if="!isInterval && previewTimes.length" class="preview">
        <div class="preview-title">未来 3 次执行时间</div>
        <div v-for="time in previewTimes" :key="time" class="preview-time mono">{{ time }}</div>
      </div>
    </el-form>

    <template #footer-extra>
      <el-button v-if="!isInterval" :loading="previewing" @click="preview">预览执行时间</el-button>
    </template>
  </FormDialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { previewJobSchedule, updateJobSchedule } from '../../api/system'
import FormDialog from '../../components/FormDialog.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  job: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue', 'submitted'])

const formRef = ref()
const form = reactive({ interval: 30, scheduleExpr: '' })
const previewTimes = ref([])
const previewing = ref(false)

const isInterval = computed(() => props.job?.scheduleType === 'INTERVAL')

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})

watch(
  () => [props.modelValue, props.job],
  ([open, job]) => {
    if (!open || !job) return
    previewTimes.value = []
    if (job.scheduleType === 'INTERVAL') {
      form.interval = Number(job.scheduleExpr)
    } else {
      form.scheduleExpr = job.scheduleExpr
    }
  },
  { immediate: true }
)

const rules = computed(() => {
  if (isInterval.value) {
    return {
      interval: [
        { required: true, type: 'number', message: '请输入间隔秒数', trigger: 'change' },
        {
          validator: (_, value, callback) => {
            if (value < props.job.minSeconds || value > props.job.maxSeconds) {
              callback(new Error(`允许 ${props.job.minSeconds}~${props.job.maxSeconds} 秒`))
            } else {
              callback()
            }
          },
          trigger: 'change'
        }
      ]
    }
  }
  return {
    scheduleExpr: [{ required: true, message: '请输入 CRON 表达式', trigger: 'blur' }]
  }
})

async function preview() {
  previewing.value = true
  try {
    previewTimes.value = (await previewJobSchedule({
      id: props.job.id,
      scheduleExpr: form.scheduleExpr.trim()
    })) || []
  } catch {
    previewTimes.value = []
  } finally {
    previewing.value = false
  }
}

async function save() {
  const scheduleExpr = isInterval.value ? String(form.interval) : form.scheduleExpr.trim()
  await updateJobSchedule({ id: props.job.id, scheduleExpr })
}
</script>

<style scoped>
.hint {
  width: 100%;
  margin-top: var(--od-space-1);
  color: var(--od-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.cron-input {
  width: 100%;
}

.preview {
  margin-left: 120px;
  padding: var(--od-space-3);
  border-radius: var(--od-radius-md);
  background: var(--od-bg-subtle, var(--od-bg-code));
}

.preview-title {
  margin-bottom: var(--od-space-1);
  color: var(--od-text-secondary);
  font-size: 12px;
}

.preview-time {
  color: var(--od-text-primary);
  font-size: 13px;
  line-height: 20px;
}
</style>
