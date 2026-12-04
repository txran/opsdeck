<template>
  <el-tag :type="meta.tag" disable-transitions>{{ meta.label }}</el-tag>
</template>

<script setup>
import { computed } from 'vue'
import { entry } from '../constants/status'

/**
 * 状态标签：传入 constants/status.js 里的映射表与状态值。
 * 用法：<StatusTag :map="ONLINE_STATUS" :value="row.onlineStatus" />
 */
const props = defineProps({
  map: { type: Object, required: true },
  value: { type: [String, Number], default: '' }
})

const meta = computed(() => entry(props.map, props.value))
</script>
