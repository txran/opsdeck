<template>
  <PageContainer description="按服务视角或实例视角查看与管理">
    <ContentCard>
      <el-tabs v-model="view" class="view-tabs" @tab-change="onTabChange">
        <el-tab-pane label="服务" name="apps" lazy>
          <AppListView />
        </el-tab-pane>
        <el-tab-pane label="实例总览" name="instances" lazy>
          <InstanceListView />
        </el-tab-pane>
      </el-tabs>
    </ContentCard>
  </PageContainer>
</template>

<script setup>
/**
 * 服务域的统一入口。
 * 实例从属于服务，不该和「服务」在左侧并列为两个一级菜单，
 * 所以这里用视角切换：默认按服务浏览，需要跨服务排查时切到实例总览。
 */
import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import AppListView from './AppListView.vue'
import InstanceListView from '../instance/InstanceListView.vue'

const route = useRoute()
const router = useRouter()
const view = ref('apps')

function onTabChange(name) {
  router.replace({ path: '/apps', query: name === 'instances' ? { view: 'instances' } : {} })
}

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
.view-tabs :deep(.el-tabs__header) {
  margin-bottom: var(--od-space-4);
}
</style>
