<template>
  <div class="stat-card" :class="`tone-${tone}`">
    <div class="stat-main">
      <div class="stat-text">
        <div class="stat-label">{{ label }}</div>
        <div class="stat-value">
          {{ value }}
          <span v-if="unit" class="stat-unit">{{ unit }}</span>
        </div>
      </div>
      <div v-if="$slots.icon" class="stat-icon">
        <slot name="icon" />
      </div>
    </div>
    <div v-if="$slots.default" class="stat-desc">
      <slot />
    </div>
  </div>
</template>

<script setup>
defineProps({
  label: { type: String, required: true },
  value: { type: [String, Number], default: '-' },
  unit: { type: String, default: '' },
  tone: {
    type: String,
    default: 'primary',
    validator: (value) => ['primary', 'success', 'warning', 'danger', 'info'].includes(value)
  }
})
</script>

<style scoped>
.stat-card {
  --stat-tone: var(--od-color-primary);
  --stat-soft: var(--od-color-primary-soft);
  padding: var(--od-space-5);
  background: var(--od-bg-card);
  border: 1px solid var(--od-border-color);
  border-radius: var(--od-radius-lg);
  box-shadow: var(--od-shadow-card);
}

.stat-card.tone-success {
  --stat-tone: var(--od-color-success);
  --stat-soft: var(--od-color-success-soft);
}

.stat-card.tone-warning {
  --stat-tone: var(--od-color-warning);
  --stat-soft: var(--od-color-warning-soft);
}

.stat-card.tone-danger {
  --stat-tone: var(--od-color-danger);
  --stat-soft: var(--od-color-danger-soft);
}

.stat-card.tone-info {
  --stat-tone: var(--od-color-info);
  --stat-soft: var(--od-color-info-soft);
}

.stat-main {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--od-space-3);
}

.stat-label {
  color: var(--od-text-secondary);
  font-size: 13px;
}

.stat-value {
  margin-top: var(--od-space-2);
  color: var(--od-text-primary);
  font-size: 24px;
  font-weight: 600;
  line-height: 1.3;
}

.stat-unit {
  margin-left: var(--od-space-1);
  color: var(--od-text-secondary);
  font-size: 13px;
  font-weight: 400;
}

.stat-icon {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: var(--od-radius-md);
  background: var(--stat-soft);
  color: var(--stat-tone);
}

.stat-desc {
  display: flex;
  flex-wrap: wrap;
  gap: var(--od-space-3);
  margin-top: var(--od-space-2);
  color: var(--od-text-secondary);
  font-size: 12px;
}
</style>
