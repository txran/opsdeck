<template>
  <div class="page">
    <el-card>
      <div class="head">
        <div class="title">新建部署</div>
        <el-button :icon="Back" @click="$router.back()">返回</el-button>
      </div>
      <div class="muted">选择版本与服务器，预检通过后提交；部署进度在任务详情页查看。</div>
    </el-card>
    <DeployCreateDialog ref="dialog" :apps="services" @created="onCreated" />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Back } from '@element-plus/icons-vue'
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
.page {
  padding: 16px;
}

.head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.title {
  font-size: 16px;
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
  margin-top: 6px;
}
</style>
