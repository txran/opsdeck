<template>
  <div class="page" v-loading="loading">
    <el-card>
      <template #header>
        <div class="head">
          <div>
            <div class="title">系统设置</div>
            <div class="muted">采集开关、间隔与保留天数改完即时生效，不需要重启平台。</div>
          </div>
          <div class="actions">
            <el-button @click="restoreDefaults">恢复默认</el-button>
            <el-button type="primary" :loading="saving" @click="save">保存</el-button>
          </div>
        </div>
      </template>

      <el-form label-width="180px" class="form">
        <el-form-item v-for="item in configs" :key="item.configKey" :label="labelOf(item.configKey)">
          <div class="row">
            <el-switch
              v-if="item.valueType === 'BOOL'"
              v-model="values[item.configKey]"
              :disabled="!item.editable"
            />
            <el-input-number
              v-else-if="item.valueType === 'INT'"
              v-model="numbers[item.configKey]"
              :min="rangeOf(item.configKey).min"
              :max="rangeOf(item.configKey).max"
              :disabled="!item.editable"
              controls-position="right"
              style="width: 180px"
            />
            <el-input
              v-else
              v-model="values[item.configKey]"
              :disabled="!item.editable"
              style="width: 320px"
            />
            <span class="muted desc">{{ item.description }}</span>
          </div>
          <div class="help">{{ rangeText(item.configKey) }}</div>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getConfig, updateConfig } from '../../api/system'

const loading = ref(false)
const saving = ref(false)
const configs = ref([])
const values = reactive({})
const numbers = reactive({})

const DEFAULTS = {
  'metric.collect.enabled': 'true',
  'metric.collect.interval.sec': '60',
  'metric.raw.retain.days': '7',
  'metric.agg.retain.days': '90',
  'server.probe.interval.sec': '30'
}

const LABELS = {
  'metric.collect.enabled': '指标采集开关',
  'metric.collect.interval.sec': '指标采集间隔（秒）',
  'metric.raw.retain.days': '原始指标保留天数',
  'metric.agg.retain.days': '聚合指标保留天数',
  'server.probe.interval.sec': '服务器探活间隔（秒）'
}

const RANGES = {
  'metric.collect.interval.sec': { min: 10, max: 3600, text: '允许 10~3600 秒' },
  'metric.raw.retain.days': { min: 1, max: 90, text: '允许 1~90 天' },
  'metric.agg.retain.days': { min: 7, max: 3650, text: '允许 7~3650 天' },
  'server.probe.interval.sec': { min: 10, max: 600, text: '允许 10~600 秒' }
}

function labelOf(key) {
  return LABELS[key] || key
}

function rangeOf(key) {
  return RANGES[key] || { min: 0, max: 999999 }
}

function rangeText(key) {
  return RANGES[key]?.text || ''
}

function fillValues(list) {
  for (const item of list) {
    if (item.valueType === 'INT') {
      numbers[item.configKey] = Number(item.configValue)
    } else if (item.valueType === 'BOOL') {
      values[item.configKey] = item.configValue === 'true'
    } else {
      values[item.configKey] = item.configValue
    }
  }
}

async function load() {
  loading.value = true
  try {
    configs.value = (await getConfig()) || []
    fillValues(configs.value)
  } finally {
    loading.value = false
  }
}

function restoreDefaults() {
  for (const item of configs.value) {
    const value = DEFAULTS[item.configKey]
    if (value == null) continue
    if (item.valueType === 'INT') {
      numbers[item.configKey] = Number(value)
    } else if (item.valueType === 'BOOL') {
      values[item.configKey] = value === 'true'
    } else {
      values[item.configKey] = value
    }
  }
  ElMessage.info('已填入默认值，点击保存后生效')
}

async function save() {
  saving.value = true
  try {
    const items = configs.value.map((item) => ({
      configKey: item.configKey,
      configValue: item.valueType === 'INT'
        ? String(numbers[item.configKey])
        : item.valueType === 'BOOL'
          ? String(values[item.configKey])
          : String(values[item.configKey] ?? '')
    }))
    await updateConfig(items)
    ElMessage.success('已保存，热生效')
    await load()
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.page {
  padding: 16px;
}

.head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
}

.title {
  font-size: 16px;
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.desc {
  margin-left: 12px;
}

.help {
  color: #c0c4cc;
  font-size: 12px;
  line-height: 18px;
}

.row {
  display: flex;
  align-items: center;
}

.actions {
  display: flex;
  gap: 8px;
}

.form {
  max-width: 760px;
}
</style>
