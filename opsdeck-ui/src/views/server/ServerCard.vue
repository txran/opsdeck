<template>
  <article class="server-card" :class="statusClass">
    <header class="card-head">
      <div class="head-text">
        <router-link :to="`/servers/${server.id}`" class="server-name">{{ server.serverName }}</router-link>
        <div class="server-meta">
          <span class="mono">{{ server.hostIp }}</span>
          <span>{{ accessLabel }}</span>
          <span class="mono">{{ server.accessPort }}</span>
        </div>
      </div>
      <StatusTag :map="ONLINE_STATUS" :value="server.onlineStatus" />
    </header>

    <div class="rings">
      <UsageRing label="CPU" :value="num(server.cpuUsage)" :tone="ringTone('primary', server.cpuUsage)" :detail="server.cpuArch || ''" />
      <UsageRing
        label="内存"
        :value="num(server.memUsage)"
        :tone="ringTone('warning', server.memUsage)"
        :detail="compactUsage(server.memUsedMb, server.memTotalMb)"
      />
      <UsageRing
        label="磁盘"
        :value="num(server.diskUsage)"
        :tone="ringTone('success', server.diskUsage)"
        :detail="compactUsage(server.diskUsedMb, server.diskTotalMb)"
      />
    </div>

    <dl class="facts">
      <template v-if="server.serverType === 'REPO'">
        <div class="fact wide">
          <dt>存放根目录</dt>
          <dd class="mono" :title="server.repoRoot || ''">{{ server.repoRoot || '-' }}</dd>
        </div>
        <div class="fact">
          <dt>磁盘剩余</dt>
          <dd class="mono">{{ freeText }}</dd>
        </div>
        <div class="fact">
          <dt>创建时间</dt>
          <dd class="mono">{{ server.createTime || '-' }}</dd>
        </div>
      </template>
      <template v-else>
        <div class="fact">
          <dt>实例</dt>
          <dd class="mono">{{ server.runningCount ?? 0 }} / {{ server.instanceCount ?? 0 }}</dd>
        </div>
        <div class="fact">
          <dt>默认 JDK</dt>
          <dd>{{ server.defaultJdkMajor ? `JDK ${server.defaultJdkMajor}` : '-' }}</dd>
        </div>
        <div class="fact">
          <dt>服务端口池</dt>
          <dd v-if="server.servicePortStart != null && server.servicePortEnd != null" class="mono">
            {{ server.servicePortStart }} ~ {{ server.servicePortEnd }}
          </dd>
          <dd v-else><el-tag type="warning" size="small" disable-transitions>待配置</el-tag></dd>
        </div>
        <div class="fact">
          <dt>操作系统</dt>
          <dd :title="server.osName || ''">{{ server.osName || '-' }}</dd>
        </div>
        <div class="fact wide">
          <dt>实例安装目录</dt>
          <dd v-if="server.installRootConfigured" class="mono" :title="server.installRoot || ''">
            {{ server.installRoot || '-' }}
          </dd>
          <dd v-else><el-tag type="warning" size="small" disable-transitions>待配置</el-tag></dd>
        </div>
      </template>
    </dl>

    <footer class="card-foot">
      <span class="created mono" v-if="server.serverType !== 'REPO'">{{ server.createTime || '' }}</span>
      <span class="created mono" v-else></span>
      <div class="card-actions">
        <el-button link type="primary" @click="emit('edit', server)">编辑</el-button>
        <el-button link type="danger" @click="emit('remove', server)">删除</el-button>
      </div>
    </footer>
  </article>
</template>

<script setup>
import { computed } from 'vue'
import StatusTag from '../../components/StatusTag.vue'
import UsageRing from '../../components/UsageRing.vue'
import { ACCESS_TYPE, ONLINE_STATUS, entry } from '../../constants/status'

const props = defineProps({
  server: { type: Object, required: true }
})
const emit = defineEmits(['edit', 'remove'])

const accessLabel = computed(() => entry(ACCESS_TYPE, props.server.accessType).label)

const statusClass = computed(() => {
  if (props.server.onlineStatus === 'LOST') return 'is-lost'
  if (props.server.onlineStatus === 'OFFLINE') return 'is-offline'
  return ''
})

const freeText = computed(() => {
  const { diskTotalMb, diskUsedMb } = props.server
  if (diskTotalMb == null || diskUsedMb == null) return '-'
  return fmtMb(diskTotalMb - diskUsedMb)
})

function num(value) {
  if (value === null || value === undefined || value === '') return null
  const n = Number(value)
  return Number.isNaN(n) ? null : n
}

/** 离线/失联的指标视为过期，统一置灰；在线时超过 90% 切换为危险色 */
function ringTone(base, value) {
  if (props.server.onlineStatus !== 'ONLINE') return 'info'
  const n = num(value)
  return n !== null && n >= 90 ? 'danger' : base
}

function compactUsage(usedMb, totalMb) {
  if (usedMb == null || totalMb == null) return '-'
  if (totalMb >= 1024) return `${(usedMb / 1024).toFixed(1)}/${(totalMb / 1024).toFixed(1)} GB`
  return `${usedMb}/${totalMb} MB`
}

function fmtMb(mb) {
  if (mb == null) return '-'
  if (mb >= 1024) return `${(mb / 1024).toFixed(1)} GB`
  return `${mb} MB`
}
</script>

<style scoped>
.server-card {
  display: flex;
  flex-direction: column;
  gap: var(--od-space-5);
  padding: var(--od-space-6);
  background: var(--od-bg-card);
  border: 1px solid var(--od-border-color);
  border-radius: var(--od-radius-lg);
  box-shadow: var(--od-shadow-card);
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.server-card:not(.is-offline):not(.is-lost):hover {
  border-color: var(--od-color-primary);
}

/* 离线：中性底色，指标环变灰，提示数据已过期 */
.server-card.is-offline {
  background: var(--od-bg-subtle);
  border-color: var(--od-border-color);
}

.server-card.is-offline .rings {
  background: var(--od-bg-card);
}

/* 失联：危险色边框与浅红底，快速区分于离线 */
.server-card.is-lost {
  background: var(--od-color-danger-soft);
  border-color: var(--od-color-danger);
}

.server-card.is-lost .rings {
  background: var(--od-bg-card);
}

.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--od-space-3);
}

.head-text {
  min-width: 0;
}

.server-name {
  display: block;
  overflow: hidden;
  color: var(--od-text-primary);
  font-size: 15px;
  font-weight: 600;
  text-decoration: none;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.server-name:hover {
  color: var(--od-color-primary);
}

.server-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--od-space-2);
  margin-top: var(--od-space-1);
  color: var(--od-text-secondary);
  font-size: 12px;
}

.rings {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--od-space-3);
  padding: var(--od-space-4);
  background: var(--od-bg-subtle);
  border-radius: var(--od-radius-md);
}

.facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--od-space-3) var(--od-space-5);
  margin: 0;
}

.fact {
  min-width: 0;
}

.fact.wide {
  grid-column: 1 / -1;
}

.fact dt {
  color: var(--od-text-secondary);
  font-size: 12px;
}

.fact dd {
  margin: var(--od-space-1) 0 0;
  overflow: hidden;
  color: var(--od-text-primary);
  font-size: 13px;
  line-height: 1.5;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fact dd.mono {
  font-size: 12px;
}

.card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--od-space-2);
  margin-top: auto;
  padding-top: var(--od-space-4);
  border-top: 1px solid var(--od-border-color);
}

.created {
  color: var(--od-text-muted);
  font-size: 11px;
}

.card-actions {
  display: flex;
  align-items: center;
  gap: var(--od-space-1);
  margin-left: auto;
}

@media (prefers-reduced-motion: reduce) {
  .server-card {
    transition: none;
  }
}
</style>
