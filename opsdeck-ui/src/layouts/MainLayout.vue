<template>
  <el-container class="layout">
    <el-aside width="224px" class="aside">
      <div class="brand">
        <span class="brand-mark">OD</span>
        <span class="brand-name">OpsDeck</span>
      </div>
      <el-menu :default-active="activeMenu" router class="side-menu">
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
        <div class="header-left" />
        <div class="header-right">
          <div class="scope-pill">
            <el-icon class="scope-pill-icon"><OfficeBuilding /></el-icon>
            <el-select v-model="scopeValue" class="scope-select" placeholder="部门 / 环境" @change="handleScopeChange">
              <el-option
                v-for="scope in auth.scopes"
                :key="scopeKey(scope)"
                :label="scopeLabel(scope)"
                :value="scopeKey(scope)"
              />
            </el-select>
          </div>
          <el-dropdown @command="handleCommand">
            <span class="user">
              <span class="user-avatar">{{ userInitial }}</span>
              <span class="user-name">{{ auth.user?.displayName || auth.user?.username }}</span>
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
import { ArrowDown, OfficeBuilding } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../store/auth'
import { scopeLabel } from '../utils/scope'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const userInitial = computed(() => {
  const name = auth.user?.displayName || auth.user?.username || '?'
  return name.trim().charAt(0).toUpperCase()
})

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
  display: flex;
  flex-direction: column;
  background: var(--od-sidebar-bg);
}

.brand {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: var(--od-space-2);
  height: 56px;
  padding: 0 var(--od-space-4);
  color: var(--od-text-inverse);
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: var(--od-radius-md);
  background: var(--od-sidebar-active-bg);
  color: var(--od-text-inverse);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0;
}

.side-menu {
  flex: 1;
  overflow-y: auto;
  border-right: none;
  --el-menu-bg-color: transparent;
  --el-menu-text-color: var(--od-sidebar-text);
  --el-menu-active-color: var(--od-text-inverse);
  --el-menu-hover-bg-color: var(--od-sidebar-hover-bg);
  --el-menu-item-height: 40px;
  --el-menu-sub-item-height: 38px;
  --el-menu-base-level-padding: var(--od-space-4);
  --el-menu-border-color: transparent;
}

.side-menu :deep(.el-menu-item),
.side-menu :deep(.el-sub-menu__title) {
  height: 40px;
  margin: var(--od-space-1) var(--od-space-3);
  border-radius: var(--od-radius-md);
  line-height: 40px;
}

.side-menu :deep(.el-menu-item.is-active) {
  background: var(--od-sidebar-active-bg);
  color: var(--od-text-inverse);
}

.side-menu :deep(.el-sub-menu .el-menu-item) {
  height: 38px;
  line-height: 38px;
}

.header {
  --el-header-height: 56px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 var(--od-space-6);
  background: var(--od-bg-card);
  border-bottom: 1px solid var(--od-border-color);
}

.header-right {
  display: flex;
  align-items: center;
  gap: var(--od-space-4);
}

.scope-pill {
  display: inline-flex;
  align-items: center;
  gap: var(--od-space-2);
  height: 36px;
  padding: 0 var(--od-space-3);
  border: 1px solid transparent;
  border-radius: 999px;
  background: var(--od-color-primary-soft);
  color: var(--od-color-primary);
}

.scope-pill:hover {
  border-color: var(--od-color-primary);
}

.scope-pill-icon {
  flex-shrink: 0;
  font-size: 15px;
}

.scope-select {
  width: 170px;
}

.scope-pill :deep(.el-select__wrapper) {
  min-height: 30px;
  padding: 0;
  background: transparent;
  box-shadow: none;
}

.scope-pill :deep(.el-select__selected-item) {
  color: var(--od-color-primary);
  font-weight: 500;
}

.scope-pill :deep(.el-select__caret) {
  color: var(--od-color-primary);
}

.user {
  display: inline-flex;
  align-items: center;
  gap: var(--od-space-2);
  color: var(--od-text-primary);
  cursor: pointer;
}

.user-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 999px;
  background: var(--od-color-primary-soft);
  color: var(--od-color-primary);
  font-size: 12px;
  font-weight: 600;
}

.main {
  padding: var(--od-space-6);
  background: var(--od-bg-page);
}
</style>
