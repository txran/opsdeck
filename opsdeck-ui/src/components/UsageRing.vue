<template>
  <div class="usage-ring" :class="`tone-${tone}`" role="img" :aria-label="ariaLabel">
    <div class="ring-wrap">
      <svg class="ring-svg" viewBox="0 0 72 72" fill="none" aria-hidden="true">
        <circle class="ring-track" cx="36" cy="36" :r="RADIUS" />
        <circle
          class="ring-progress"
          cx="36"
          cy="36"
          :r="RADIUS"
          :stroke-dasharray="CIRCUMFERENCE"
          :stroke-dashoffset="dashOffset"
          transform="rotate(-90 36 36)"
        />
      </svg>
      <div class="ring-center">
        <span class="ring-value">{{ displayValue }}</span>
        <span v-if="hasValue" class="ring-unit">%</span>
      </div>
    </div>
    <div class="ring-label">{{ label }}</div>
    <div class="ring-detail">{{ detail }}</div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 百分比环形指标（类似手机电量环）。value 为空时显示空环与 -。
 * 颜色由 tone 映射到设计 token，不在组件内写死色值。
 */
const props = defineProps({
  label: { type: String, required: true },
  value: { type: [Number, String], default: null },
  detail: { type: String, default: '' },
  tone: {
    type: String,
    default: 'primary',
    validator: (value) => ['primary', 'success', 'warning', 'danger', 'info'].includes(value)
  }
})

const RADIUS = 30
const CIRCUMFERENCE = 2 * Math.PI * RADIUS

const numeric = computed(() => {
  if (props.value === null || props.value === undefined || props.value === '') return null
  const n = Number(props.value)
  return Number.isNaN(n) ? null : n
})
const hasValue = computed(() => numeric.value !== null)
const clamped = computed(() => Math.min(100, Math.max(0, numeric.value ?? 0)))
const dashOffset = computed(() => CIRCUMFERENCE * (1 - clamped.value / 100))
const displayValue = computed(() => numeric.value === null ? '-' : formatNumber(numeric.value))
const ariaLabel = computed(() => `${props.label} ${hasValue.value ? displayValue.value + '%' : '无数据'}`)

function formatNumber(value) {
  return Number.isInteger(value) ? String(value) : value.toFixed(1)
}
</script>

<style scoped>
.usage-ring {
  --ring-color: var(--od-color-primary);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--od-space-1);
  min-width: 0;
}

.usage-ring.tone-success {
  --ring-color: var(--od-color-success);
}

.usage-ring.tone-warning {
  --ring-color: var(--od-color-warning);
}

.usage-ring.tone-danger {
  --ring-color: var(--od-color-danger);
}

.usage-ring.tone-info {
  --ring-color: var(--od-color-info);
}

.ring-wrap {
  position: relative;
  width: 68px;
  height: 68px;
}

.ring-svg {
  display: block;
  width: 100%;
  height: 100%;
}

.ring-track {
  fill: none;
  stroke: var(--od-border-color);
  stroke-width: 6;
}

.ring-progress {
  fill: none;
  stroke: var(--ring-color);
  stroke-width: 6;
  stroke-linecap: round;
  transition: stroke-dashoffset 0.4s ease;
}

.ring-center {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: baseline;
  justify-content: center;
  padding-top: var(--od-space-5);
}

.ring-value {
  color: var(--od-text-primary);
  font-size: 17px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}

.ring-unit {
  color: var(--od-text-secondary);
  font-size: 11px;
  font-weight: 400;
}

.ring-label {
  color: var(--od-text-primary);
  font-size: 12px;
  font-weight: 500;
}

.ring-detail {
  min-height: 1.4em;
  max-width: 100%;
  overflow: hidden;
  color: var(--od-text-muted);
  font-family: var(--od-font-mono);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (prefers-reduced-motion: reduce) {
  .ring-progress {
    transition: none;
  }
}
</style>
