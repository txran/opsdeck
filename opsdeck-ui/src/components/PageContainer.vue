<template>
  <div class="page-container">
    <div v-if="displayTitle || description || $slots.extra" class="page-header">
      <div class="page-heading">
        <h1 v-if="displayTitle" class="page-title">{{ displayTitle }}</h1>
        <p v-if="description" class="page-desc">{{ description }}</p>
      </div>
      <div v-if="$slots.extra" class="page-extra">
        <slot name="extra" />
      </div>
    </div>
    <slot />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const props = defineProps({
  title: { type: String, default: '' },
  description: { type: String, default: '' }
})

const route = useRoute()
const displayTitle = computed(() => props.title || route.meta?.title || '')
</script>

<style scoped>
.page-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--od-space-4);
  margin-bottom: var(--od-space-4);
}

.page-heading {
  display: flex;
  align-items: baseline;
  gap: var(--od-space-3);
  min-width: 0;
}

.page-title {
  margin: 0;
  color: var(--od-text-primary);
  font-size: 20px;
  font-weight: 600;
  line-height: 1.4;
}

.page-desc {
  margin: 0;
  color: var(--od-text-secondary);
  font-size: 13px;
}

.page-extra {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: var(--od-space-2);
}
</style>
