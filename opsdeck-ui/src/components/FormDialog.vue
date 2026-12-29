<template>
  <el-dialog
    v-model="visible"
    :title="title"
    :width="dialogWidth"
    :close-on-click-modal="false"
    destroy-on-close
    class="form-dialog"
  >
    <slot />
    <template #footer>
      <div class="form-dialog-footer">
        <div class="form-dialog-extra">
          <slot name="footer-extra" />
        </div>
        <div class="form-dialog-actions">
          <el-button @click="visible = false">取消</el-button>
          <el-button type="primary" :loading="loading" @click="handleSubmit">确定</el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'

const WIDTH_MAP = { sm: '480px', md: '560px', lg: '760px' }

const props = defineProps({
  modelValue: { type: Boolean, required: true },
  title: { type: String, default: '' },
  width: { type: [String, Number], default: 'md' },
  submit: { type: Function, required: true },
  formRef: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue', 'submitted'])

const dialogWidth = computed(() => {
  if (typeof props.width === 'number') return `${props.width}px`
  return WIDTH_MAP[props.width] || props.width
})

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})

const loading = ref(false)

async function handleSubmit() {
  if (loading.value) return
  if (props.formRef?.validate) {
    try {
      const valid = await props.formRef.validate()
      if (valid === false) return
    } catch {
      return
    }
  }
  loading.value = true
  try {
    await props.submit()
    visible.value = false
    emit('submitted')
  } catch {
    // 提交失败保持弹窗打开；错误提示由请求拦截器/表单校验统一处理
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.form-dialog-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--od-space-2);
}

.form-dialog-extra,
.form-dialog-actions {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
}
</style>
