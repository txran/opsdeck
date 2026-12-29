<template>
  <FormDialog
    v-model="visible"
    title="选择实例安装目录"
    :width="640"
    :submit="selectCurrent"
    :confirm-disabled="!listing || loading"
    confirm-text="使用此目录"
    append-to-body
  >
    <div class="browser">
      <div class="browser-bar">
        <div class="path-row">
          <el-button :disabled="!listing?.parent" @click="load(listing.parent)">上一级</el-button>
          <span class="mono current-path" :title="listing?.path">{{ displayPath }}</span>
        </div>
        <div class="bar-actions">
          <el-button :loading="loading" @click="load(listing?.path)">刷新</el-button>
          <el-button type="primary" plain @click="promptCreate">新建文件夹</el-button>
        </div>
      </div>

      <div class="hint">只能浏览登录用户主目录（~）内的文件夹，点击文件夹进入，新建的文件夹建在当前目录下。</div>

      <div class="entry-list" v-loading="loading">
        <button
          v-for="entry in entries"
          :key="entry.path"
          type="button"
          class="entry"
          :class="{ file: !entry.directory }"
          :disabled="!entry.directory"
          @click="entry.directory && load(entry.path)"
        >
          <el-icon class="entry-icon">
            <Folder v-if="entry.directory" />
            <Document v-else />
          </el-icon>
          <span class="entry-name">{{ entry.name }}</span>
        </button>
        <div v-if="!loading && entries.length === 0" class="empty">当前目录为空</div>
      </div>
    </div>
  </FormDialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Folder } from '@element-plus/icons-vue'
import FormDialog from '../../components/FormDialog.vue'
import { browseServerDir, createServerDir } from '../../api/server'

const props = defineProps({
  modelValue: { type: Boolean, required: true },
  /** 测试连接通过后的连接信息：SSH 字段或 { serverId } */
  connection: { type: Object, default: null },
  initialPath: { type: String, default: null }
})
const emit = defineEmits(['update:modelValue', 'select'])

const visible = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})

const loading = ref(false)
const listing = ref(null)

const entries = computed(() => listing.value?.entries || [])
const displayPath = computed(() => {
  if (!listing.value) return '~'
  const { home, path } = listing.value
  if (path === home) return '~'
  if (home === '/') return path
  return path.startsWith(home + '/') ? '~' + path.slice(home.length) : path
})

watch(visible, (value) => {
  if (value) {
    listing.value = null
    load(props.initialPath)
  }
})

async function load(path) {
  if (!props.connection) return
  loading.value = true
  try {
    const body = { ...props.connection }
    if (path) body.path = path
    listing.value = await browseServerDir(body)
  } catch {
    // 错误提示由请求拦截器统一弹出
  } finally {
    loading.value = false
  }
}

async function promptCreate() {
  if (!listing.value) return
  let name
  try {
    const result = await ElMessageBox.prompt('文件夹名称', '新建文件夹', {
      confirmButtonText: '创建',
      cancelButtonText: '取消',
      inputPlaceholder: '例如 services',
      inputValidator: (value) => {
        const text = (value || '').trim()
        if (!/^[A-Za-z0-9._-]+$/.test(text) || text === '.' || text === '..') {
          return '只能包含字母、数字和 . - _，且不能是 . 或 ..'
        }
        return true
      }
    })
    name = (result.value || '').trim()
  } catch {
    return
  }
  if (!name) return
  loading.value = true
  try {
    await createServerDir({ ...props.connection, path: listing.value.path, name })
    ElMessage.success('已新建文件夹')
    await load(listing.value.path)
  } catch {
    // 错误提示由请求拦截器统一弹出
  } finally {
    loading.value = false
  }
}

async function selectCurrent() {
  if (!listing.value) {
    throw new Error('目录尚未加载')
  }
  emit('select', listing.value.path)
}
</script>

<style scoped>
.browser {
  display: flex;
  flex-direction: column;
  gap: var(--od-space-3);
}

.browser-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--od-space-3);
}

.path-row,
.bar-actions {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
}

.current-path {
  max-width: 260px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--od-text-primary);
  font-size: 13px;
}

.hint {
  color: var(--od-text-secondary);
  font-size: 12px;
  line-height: 1.7;
}

.entry-list {
  max-height: 45vh;
  min-height: 180px;
  overflow-y: auto;
  border: 1px solid var(--od-border-color);
  border-radius: var(--od-radius-md);
  padding: var(--od-space-1);
}

.entry {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
  width: 100%;
  padding: var(--od-space-2) var(--od-space-3);
  border: none;
  border-radius: var(--od-radius-sm);
  background: transparent;
  color: var(--od-text-primary);
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.entry:hover:not(:disabled) {
  background: var(--od-bg-subtle);
}

.entry.file,
.entry:disabled {
  color: var(--od-text-muted);
  cursor: default;
}

.entry-icon {
  color: var(--od-color-primary);
}

.entry.file .entry-icon {
  color: var(--od-text-muted);
}

.entry-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.empty {
  padding: var(--od-space-7);
  color: var(--od-text-secondary);
  font-size: 13px;
  text-align: center;
}
</style>
