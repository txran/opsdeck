import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layouts/MainLayout.vue'

/**
 * 路由（技术设计 9.3）。Nginx 需要配置 try_files $uri $uri/ /index.html，刷新才不会 404。
 */
const routes = [
  {
    path: '/',
    component: MainLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('../views/dashboard/DashboardView.vue'),
        meta: { title: '看板' }
      },
      {
        path: 'settings',
        name: 'system-settings',
        component: () => import('../views/system/SystemSettingsView.vue'),
        meta: { title: '系统设置' }
      },
      {
        path: 'servers',
        name: 'server-list',
        component: () => import('../views/server/ServerListView.vue'),
        meta: { title: '服务器' }
      },
      {
        path: 'servers/:id',
        name: 'server-detail',
        component: () => import('../views/server/ServerDetailView.vue'),
        meta: { title: '服务器详情' }
      },
      {
        path: 'apps',
        name: 'app-list',
        component: () => import('../views/app/AppCenterView.vue'),
        meta: { title: '服务' }
      },
      {
        path: 'apps/:id',
        name: 'app-detail',
        component: () => import('../views/app/AppDetailView.vue'),
        meta: { title: '服务详情' }
      },
      {
        path: 'apps/:id/deploy',
        name: 'app-deploy',
        component: () => import('../views/deploy/DeployCreateView.vue'),
        meta: { title: '新建部署' }
      },
      {
        path: 'instances/:id',
        name: 'instance-detail',
        component: () => import('../views/instance/InstanceDetailView.vue'),
        meta: { title: '实例详情' }
      },
      {
        // 实例没有独立的一级页面，保留旧链接跳到服务页的实例视角
        path: 'instances',
        redirect: { path: '/apps', query: { view: 'instances' } }
      },
      {
        path: 'deploy-tasks',
        name: 'deploy-task-list',
        component: () => import('../views/deploy/DeployListView.vue'),
        meta: { title: '部署任务' }
      },
      {
        path: 'deploy-tasks/:id',
        name: 'deploy-task-detail',
        component: () => import('../views/deploy/DeployDetailView.vue'),
        meta: { title: '部署详情' }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.afterEach((to) => {
  document.title = to.meta?.title ? `${to.meta.title} - OMP` : 'OMP 微服务运维管理平台'
})

export default router
