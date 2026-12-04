<template>
  <div class="page">
    <el-card class="view-card">
      <el-tabs v-model="view" @tab-change="onTabChange">
        <el-tab-pane label="服务" name="apps" lazy>
          <AppListView />
        </el-tab-pane>
        <el-tab-pane label="实例总览" name="instances" lazy>
          <InstanceListView />
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup>
/**
 * 服务域的统一入口。
 * 实例从属于服务，不该和「服务」在左侧并列为两个一级菜单，
 * 所以这里用视角切换：默认按服务浏览，需要跨服务排查时切到实例总览。
 */
import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppListView from './AppListView.vue'
import InstanceListView from '../instance/InstanceListView.vue'

const route = useRoute()
const router = useRouter()
const view = ref('apps')

function onTabChange(name) {
  // 视角写进 query，刷新或分享链接后还停在原来那一屏
  router.replace({ path: '/apps', query: name === 'instances' ? { view: 'instances' } : {} })
}

// 浏览器前进/后退会只改 query，这里跟着同步，避免地址和内容对不上
watch(
  () => route.query.view,
  (val) => {
    const target = val === 'instances' ? 'instances' : 'apps'
    if (view.value !== target) view.value = target
  }
)

onMounted(() => {
  view.value = route.query.view === 'instances' ? 'instances' : 'apps'
})
</script>

<style scoped>
/* 子视图自带 .page 与 el-card，这里只保留一层外壳，避免双层卡片和双份留白 */
.view-card :deep(.el-card__body) {
  padding: 4px 16px 16px;
}

.view-card :deep(.page) {
  padding: 0;
}

.view-card :deep(.page .el-card) {
  border: none;
  box-shadow: none;
  background: transparent;
}

.view-card :deep(.page .el-card__body) {
  padding: 0;
}
</style>
