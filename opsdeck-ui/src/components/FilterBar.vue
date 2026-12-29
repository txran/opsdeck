<template>
  <div class="filter-bar">
    <el-form :model="model" label-width="84px" @submit.prevent="emit('search')">
      <div class="filter-grid">
        <slot />
        <div class="filter-actions">
          <slot name="actions" />
          <el-button @click="emit('reset')">重置</el-button>
          <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
        </div>
      </div>
    </el-form>
  </div>
</template>

<script setup>
defineProps({
  model: { type: Object, default: () => ({}) },
  loading: { type: Boolean, default: false }
})

const emit = defineEmits(['search', 'reset'])
</script>

<style scoped>
.filter-bar {
  padding-bottom: var(--od-space-4);
  margin-bottom: var(--od-space-4);
  border-bottom: 1px solid var(--od-border-color);
}

.filter-grid {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--od-space-3) var(--od-space-4);
}

.filter-grid :deep(.el-form-item) {
  flex: 1 1 240px;
  min-width: 0;
  margin-bottom: 0;
}

.filter-grid :deep(.el-input),
.filter-grid :deep(.el-select) {
  width: 100%;
}

.filter-actions {
  display: flex;
  flex-shrink: 0;
  justify-content: flex-end;
  gap: var(--od-space-2);
  margin-left: auto;
}
</style>
