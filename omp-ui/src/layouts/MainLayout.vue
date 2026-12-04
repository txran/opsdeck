<template>
  <el-container class="layout">
    <el-aside width="200px" class="aside">
      <div class="brand">OMP 运维平台</div>
      <el-menu :default-active="activeMenu" router background-color="#1f2d3d" text-color="#cfd8e3" active-text-color="#ffffff">
        <el-menu-item index="/dashboard">
          <el-icon><Odometer /></el-icon>
          <span>看板</span>
        </el-menu-item>
        <el-menu-item index="/servers">
          <el-icon><Monitor /></el-icon>
          <span>服务器</span>
        </el-menu-item>
        <el-menu-item index="/apps">
          <el-icon><Box /></el-icon>
          <span>服务</span>
        </el-menu-item>
        <el-menu-item index="/deploy-tasks">
          <el-icon><Upload /></el-icon>
          <span>部署任务</span>
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="title">{{ route.meta?.title }}</span>
        <div class="header-right">
          <el-button link :icon="Setting" @click="$router.push('/settings')">系统设置</el-button>
          <span class="env">内网环境 · 一期未启用登录</span>
        </div>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Setting } from '@element-plus/icons-vue'

const route = useRoute()

// 详情页也高亮所属的列表菜单
const activeMenu = computed(() => {
  if (route.path.startsWith('/servers')) return '/servers'
  // 实例已并入服务域，旧的 /instances 链接也归到服务菜单
  if (route.path.startsWith('/apps') || route.path.startsWith('/instances')) return '/apps'
  if (route.path.startsWith('/deploy-tasks')) return '/deploy-tasks'
  if (route.path.startsWith('/settings')) return '/settings'
  return route.path
})
</script>

<style scoped>
.layout {
  height: 100%;
}

.aside {
  background: #1f2d3d;
}

.brand {
  height: 56px;
  line-height: 56px;
  padding: 0 20px;
  color: #fff;
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.aside :deep(.el-menu) {
  border-right: none;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}

.title {
  font-size: 16px;
  font-weight: 600;
}

.env {
  color: #909399;
  font-size: 12px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.main {
  padding: 0;
}
</style>
