<template>
  <PageContainer title="新建部署" description="选择版本与服务器，预检通过后提交；部署进度在任务详情页查看">
    <template #extra>
      <el-button :icon="Back" @click="$router.back()">返回</el-button>
    </template>

    <ContentCard>
      <div class="hint">请在弹出的部署窗口中选择服务、版本与部署目标；关闭窗口可点击右上角「返回」。</div>
    </ContentCard>

    <DeployCreateDialog ref="dialog" :apps="services" @created="onCreated" />
  </PageContainer>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Back } from '@element-plus/icons-vue'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import DeployCreateDialog from './DeployCreateDialog.vue'
import { listServices } from '../../api/service'

const route = useRoute()
const router = useRouter()
const services = ref([])
const dialog = ref()

function onCreated(taskId) {
  router.push(`/deploy-tasks/${taskId}`)
}

onMounted(async () => {
  services.value = (await listServices()) || []
  await dialog.value.open(route.params.id, route.query.versionId || null)
})
</script>

<style scoped>
.hint {
  color: var(--od-text-secondary);
  font-size: 13px;
}
</style>
