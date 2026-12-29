<template>
  <component :is="cardComponent" class="query-table">
    <div v-if="$slots.header" class="qt-header">
      <slot name="header" />
    </div>

    <div v-if="$slots.search" class="qt-search">
      <el-form :model="query" label-width="84px" @submit.prevent="search">
        <div class="qt-search-grid">
          <slot name="search" :query="query" :search="search" :reset="reset" />
          <div class="qt-search-actions">
            <el-button @click="reset">重置</el-button>
            <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
          </div>
        </div>
      </el-form>
    </div>

    <div v-if="$slots.toolbar" class="qt-toolbar">
      <slot
        name="toolbar"
        :query="query"
        :search="search"
        :reset="reset"
        :reload="reload"
        :selected-rows="selectedRows"
      />
    </div>

    <el-table
      v-loading="loading"
      class="qt-table"
      :data="rows"
      :row-key="rowKey"
      v-bind="$attrs"
      @selection-change="onSelectionChange"
    >
      <el-table-column v-if="selectable" type="selection" width="48" />
      <el-table-column
        v-for="col in columns"
        :key="col.prop || col.label"
        :prop="col.prop"
        :label="col.label"
        :width="col.width"
        :min-width="col.minWidth"
        :align="col.align"
        :fixed="col.fixed"
        :show-overflow-tooltip="col.showOverflowTooltip !== false"
      >
        <template #default="{ row, $index }">
          <slot v-if="col.prop && $slots[col.prop]" :name="col.prop" :row="row" :index="$index" />
          <template v-else>{{ formatCell(col, row, $index) }}</template>
        </template>
      </el-table-column>
      <template #empty>
        <slot name="empty">
          <el-empty description="暂无数据" :image-size="80" />
        </slot>
      </template>
    </el-table>

    <div v-if="total > 0" class="qt-pagination">
      <el-pagination
        :current-page="pageNum"
        :page-size="pageSize"
        :total="total"
        :page-sizes="pageSizes"
        layout="total, sizes, prev, pager, next, jumper"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>
  </component>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import ContentCard from './ContentCard.vue'

const props = defineProps({
  columns: { type: Array, default: () => [] },
  fetch: { type: Function, required: true },
  query: { type: Object, default: () => ({}) },
  rowKey: { type: String, default: 'id' },
  selectable: { type: Boolean, default: false },
  pageSizes: { type: Array, default: () => [10, 20, 50, 100] },
  defaultPageSize: { type: Number, default: 20 },
  embedded: { type: Boolean, default: false }
})

const emit = defineEmits(['selection-change'])

const cardComponent = computed(() => (props.embedded ? 'div' : ContentCard))
const initialQuery = { ...props.query }

const rows = ref([])
const total = ref(0)
const loading = ref(false)
const pageNum = ref(1)
const pageSize = ref(props.defaultPageSize)
const selectedRows = ref([])
let requestSeq = 0

function formatCell(col, row, index) {
  if (col.formatter) return col.formatter(row?.[col.prop], row, index)
  const value = row?.[col.prop]
  return value === null || value === undefined || value === '' ? '-' : value
}

function cleanQuery() {
  const params = {}
  Object.entries(props.query).forEach(([key, value]) => {
    if (value === '' || value === null || value === undefined) return
    params[key] = value
  })
  return params
}

async function load() {
  const seq = ++requestSeq
  loading.value = true
  try {
    const res = await props.fetch({ ...cleanQuery(), pageNum: pageNum.value, pageSize: pageSize.value })
    if (seq !== requestSeq) return
    rows.value = res?.list || []
    total.value = Number(res?.total || 0)
  } catch {
    if (seq !== requestSeq) return
    rows.value = []
    total.value = 0
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function search() {
  pageNum.value = 1
  return load()
}

function reload() {
  return load()
}

function reset() {
  // query 是父页面传入的响应式筛选对象，按约定由 QueryTable 在重置时恢复初值
  Object.keys(props.query).forEach((key) => {
    // eslint-disable-next-line vue/no-mutating-props
    props.query[key] = initialQuery[key]
  })
  return search()
}

function onPageChange(page) {
  pageNum.value = page
  load()
}

function onSizeChange(size) {
  pageSize.value = size
  pageNum.value = 1
  load()
}

function onSelectionChange(selection) {
  selectedRows.value = selection
  emit('selection-change', selection)
}

onMounted(load)

defineExpose({ reload, search, reset })
</script>

<style scoped>
.qt-header {
  margin-bottom: var(--od-space-3);
}

.qt-header :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.qt-search {
  padding-bottom: var(--od-space-4);
  margin-bottom: var(--od-space-4);
  border-bottom: 1px solid var(--od-border-color);
}

.qt-search-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--od-space-3) var(--od-space-4);
  align-items: center;
}

@media (max-width: 1200px) {
  .qt-search-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .qt-search-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

.qt-search-grid :deep(.el-form-item) {
  margin-bottom: 0;
}

.qt-search-grid :deep(.el-input),
.qt-search-grid :deep(.el-select) {
  width: 100%;
}

.qt-search-actions {
  display: flex;
  grid-column: 1 / -1;
  justify-content: flex-end;
  gap: var(--od-space-2);
}

.qt-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--od-space-2);
  margin-bottom: var(--od-space-3);
}

.qt-table {
  width: 100%;
  --el-table-fixed-right-column: inset -12px 0 12px -10px rgba(15, 23, 42, 0.16);
}

.qt-table :deep(.el-scrollbar__bar.is-horizontal) {
  opacity: 1;
}

.qt-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--od-space-4);
}
</style>
