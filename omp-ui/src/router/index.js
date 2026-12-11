import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layouts/MainLayout.vue'
import { useAuthStore } from '../store/auth'

/**
 * 路由（技术设计 9.3 / 16.8）。Nginx 需要配置 try_files $uri $uri/ /index.html，刷新才不会 404。
 */
const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/login/LoginView.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('../views/error/ForbiddenView.vue'),
    meta: { title: '无权限' }
  },
  {
    path: '/',
    component: MainLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('../views/dashboard/DashboardView.vue'),
        meta: { title: '看板', perm: 'menu:dashboard' }
      },
      {
        path: 'change-password',
        name: 'change-password',
        component: () => import('../views/login/ChangePasswordView.vue'),
        meta: { title: '修改密码' }
      },
      {
        path: 'settings',
        name: 'system-settings',
        component: () => import('../views/system/SystemSettingsView.vue'),
        meta: { title: '系统配置', perm: 'menu:system:config' }
      },
      {
        path: 'system/users',
        name: 'system-user',
        component: () => import('../views/system/UserView.vue'),
        meta: { title: '用户管理', perm: 'menu:system:user' }
      },
      {
        path: 'system/roles',
        name: 'system-role',
        component: () => import('../views/system/RoleView.vue'),
        meta: { title: '角色管理', perm: 'menu:system:role' }
      },
      {
        path: 'system/permissions',
        name: 'system-permission',
        component: () => import('../views/system/PermissionView.vue'),
        meta: { title: '权限管理', perm: 'menu:system:permission' }
      },
      {
        path: 'system/departments',
        name: 'system-department',
        component: () => import('../views/system/DepartmentView.vue'),
        meta: { title: '部门管理', perm: 'menu:system:dept' }
      },
      {
        path: 'system/environments',
        name: 'system-environment',
        component: () => import('../views/system/EnvironmentView.vue'),
        meta: { title: '环境管理', perm: 'menu:system:env' }
      },
      {
        path: 'system/audit',
        name: 'system-audit',
        component: () => import('../views/system/AuditView.vue'),
        meta: { title: '操作台账', perm: 'menu:system:audit' }
      },
      {
        path: 'servers',
        name: 'server-list',
        component: () => import('../views/server/ServerListView.vue'),
        meta: { title: '服务器', perm: 'menu:server' }
      },
      {
        path: 'servers/:id',
        name: 'server-detail',
        component: () => import('../views/server/ServerDetailView.vue'),
        meta: { title: '服务器详情', perm: 'server:query' }
      },
      {
        path: 'apps',
        name: 'app-list',
        component: () => import('../views/app/AppCenterView.vue'),
        meta: { title: '服务', perm: 'menu:service' }
      },
      {
        path: 'apps/:id',
        name: 'app-detail',
        component: () => import('../views/app/AppDetailView.vue'),
        meta: { title: '服务详情', perm: 'service:query' }
      },
      {
        path: 'apps/:id/deploy',
        name: 'app-deploy',
        component: () => import('../views/deploy/DeployCreateView.vue'),
        meta: { title: '新建部署', perm: 'deploy:create' }
      },
      {
        path: 'instances/:id',
        name: 'instance-detail',
        component: () => import('../views/instance/InstanceDetailView.vue'),
        meta: { title: '实例详情', perm: 'instance:query' }
      },
      {
        // 实例没有独立的一级页面，保留旧链接跳到服务页的实例视角
        path: 'instances',
        redirect: { path: '/apps', query: { view: 'instances' } }
      },
      {
        // 部署任务列表已收进服务详情；详情路由保留，供创建/重试后跳转
        path: 'deploy-tasks/:id',
        name: 'deploy-task-detail',
        component: () => import('../views/deploy/DeployDetailView.vue'),
        meta: { title: '部署详情', perm: 'deploy:query' }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.meta?.public) {
    return auth.isLoggedIn ? '/dashboard' : true
  }
  if (!auth.isLoggedIn) {
    try {
      await auth.fetchMe()
    } catch {
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }
  if (auth.user?.mustChangePassword && to.path !== '/change-password') {
    return '/change-password'
  }
  if (to.meta?.perm && !auth.hasPerm(to.meta.perm)) {
    return '/403'
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta?.title ? `${to.meta.title} - OMP` : 'OMP 微服务运维管理平台'
})

export default router