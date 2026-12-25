import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      name: 'landing',
      component: () => import('@/pages/LandingPage.vue'),
      meta: { public: true, title: 'Enterprise Workflow Agent' }
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/pages/LoginPage.vue'),
      meta: { public: true, title: '登录工作台 · Enterprise Workflow Agent' }
    },
    {
      path: '/dashboard',
      name: 'dashboard',
      component: () => import('@/pages/DashboardPage.vue'),
      meta: { requiresAuth: true, title: '总览控制台 · Enterprise Workflow Agent' }
    },
    {
      path: '/customers',
      name: 'customers',
      component: () => import('@/pages/CustomersPage.vue'),
      meta: { requiresAuth: true, title: '客户档案管理 · Enterprise Workflow Agent' }
    },
    {
      path: '/customers/:id',
      name: 'customer-detail',
      component: () => import('@/pages/CustomerDetailPage.vue'),
      meta: { requiresAuth: true, title: '客户详情与资料清单 · Enterprise Workflow Agent' }
    },
    {
      path: '/documents',
      name: 'documents',
      component: () => import('@/pages/DocumentsPage.vue'),
      meta: { requiresAuth: true, title: '财务资料中心 · Enterprise Workflow Agent' }
    },
    {
      path: '/tasks',
      name: 'tasks',
      component: () => import('@/pages/TasksPage.vue'),
      meta: { requiresAuth: true, title: '工作流任务列表 · Enterprise Workflow Agent' }
    },
    {
      path: '/tasks/:id',
      name: 'task-detail',
      component: () => import('@/pages/TaskDetailPage.vue'),
      meta: { requiresAuth: true, title: '工作流执行详情 · Enterprise Workflow Agent' }
    },
    {
      path: '/approvals',
      name: 'approvals',
      component: () => import('@/pages/ApprovalsPage.vue'),
      meta: { requiresAuth: true, title: '人工审批中心 · Enterprise Workflow Agent' }
    },
    {
      path: '/logs',
      name: 'logs',
      component: () => import('@/pages/LogsPage.vue'),
      meta: { requiresAuth: true, title: '执行日志与评估 · Enterprise Workflow Agent' }
    },
    {
      path: '/settings',
      name: 'settings',
      component: () => import('@/pages/SettingsPage.vue'),
      meta: { requiresAuth: true, title: '系统配置 · Enterprise Workflow Agent' }
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: '/'
    }
  ]
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (typeof to.meta.title === 'string') {
    document.title = to.meta.title
  }
  if (!auth.initialized && auth.token) {
    await auth.hydrateSession()
  }
  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && auth.isAuthenticated) {
    return { path: '/dashboard' }
  }
  return true
})

export default router
