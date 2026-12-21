<template>
  <el-container class="layout">
    <el-aside width="220px" class="aside">
      <div class="brand">OpsDeck 运维平台</div>
      <el-menu
        :default-active="activeMenu"
        router
        background-color="#1f2d3d"
        text-color="#cfd8e3"
        active-text-color="#ffffff"
      >
        <template v-for="item in auth.menus" :key="item.code">
          <el-sub-menu v-if="item.children && item.children.length" :index="item.code">
            <template #title>
              <el-icon><component :is="item.icon || 'Menu'" /></el-icon>
              <span>{{ item.name }}</span>
            </template>
            <el-menu-item v-for="child in item.children" :key="child.code" :index="child.routePath">
              <el-icon><component :is="child.icon || 'Menu'" /></el-icon>
              <span>{{ child.name }}</span>
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="item.routePath">
            <el-icon><component :is="item.icon || 'Menu'" /></el-icon>
            <span>{{ item.name }}</span>
          </el-menu-item>
        </template>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <span class="title">{{ route.meta?.title }}</span>
        <div class="header-right">
          <el-select
            v-model="scopeValue"
            size="small"
            class="scope-select"
            placeholder="部门 / 环境"
            @change="handleScopeChange"
          >
            <el-option
              v-for="scope in auth.scopes"
              :key="scopeKey(scope)"
              :label="scopeLabel(scope)"
              :value="scopeKey(scope)"
            />
          </el-select>
          <el-dropdown @command="handleCommand">
            <span class="user">
              {{ auth.user?.displayName || auth.user?.username }}
              <el-icon><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="password">修改密码</el-dropdown-item>
                <el-dropdown-item command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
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
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../store/auth'
import { scopeLabel } from '../utils/scope'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const activeMenu = computed(() => {
  if (route.path.startsWith('/servers')) return '/servers'
  if (route.path.startsWith('/apps') || route.path.startsWith('/instances')) return '/apps'
  if (route.path.startsWith('/deploy-tasks')) return '/apps'
  return route.path
})

const scopeValue = computed({
  get() {
    return auth.currentScope
      ? `${auth.currentScope.departmentId}:${auth.currentScope.environmentId}`
      : ''
  },
  set() {
    // 由 handleScopeChange 提交；这里只满足 v-model 的写入
  }
})

async function handleScopeChange(value) {
  const [departmentId, environmentId] = value.split(':')
  await auth.switchScope(departmentId, environmentId)
  ElMessage.success('已切换部门与环境')
  router.go(0)
}

async function handleCommand(command) {
  if (command === 'password') {
    router.push('/change-password')
    return
  }
  if (command === 'logout') {
    await auth.logout()
    router.replace('/login')
  }
}

function scopeKey(scope) {
  return `${scope.departmentId}:${scope.environmentId}`
}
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

.header-right {
  display: flex;
  align-items: center;
  gap: 16px;
}

.scope-select {
  width: 220px;
}

.user {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  color: #303133;
}

.main {
  padding: 0;
}
</style>