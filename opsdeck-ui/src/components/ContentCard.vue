<template>
  <div class="content-card" :style="{ padding }">
    <div v-if="title || $slots.extra" class="card-header">
      <div class="card-title">{{ title }}</div>
      <div v-if="$slots.extra" class="card-extra">
        <slot name="extra" />
      </div>
    </div>
    <slot />
  </div>
</template>

<script setup>
defineProps({
  title: { type: String, default: '' },
  padding: { type: String, default: '20px' }
})
</script>

<style scoped>
.content-card {
  background: var(--od-bg-card);
  border: 1px solid var(--od-border-color);
  border-radius: var(--od-radius-lg);
  box-shadow: var(--od-shadow-card);
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--od-space-3);
  margin-bottom: var(--od-space-4);
}

.card-title {
  color: var(--od-text-primary);
  font-size: 15px;
  font-weight: 600;
}

.card-extra {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
}
</style>
