import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { pinia } from '@/stores'
import { useAuthStore } from '@/stores/auth'

/**
 * 路由表（M3-04）
 * Tab 只有三个：首页 / 门店 / 我的；门店详情与预定页从门店列表进入，不挂 Tab。
 * 预定页与「我的」需要登录（user-web-spec §2 路由守卫）。
 */
const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'home',
    component: () => import('@/views/HomeView.vue'),
    meta: { title: '首页', tab: true },
  },
  {
    path: '/stores',
    name: 'store-list',
    component: () => import('@/views/StoreListView.vue'),
    meta: { title: '门店', tab: true },
  },
  {
    path: '/stores/:storeId',
    name: 'store-detail',
    component: () => import('@/views/StoreDetailView.vue'),
    props: true,
    meta: { title: '门店详情' },
  },
  {
    path: '/stores/:storeId/booking/:roomId',
    name: 'booking',
    component: () => import('@/views/BookingView.vue'),
    props: true,
    meta: { title: '预定', requiresAuth: true },
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录' },
  },
  {
    path: '/mine',
    name: 'mine',
    component: () => import('@/views/MineView.vue'),
    meta: { title: '我的', tab: true, requiresAuth: true },
  },
  {
    path: '/mine/profile',
    name: 'mine-profile',
    component: () => import('@/views/MineProfileView.vue'),
    meta: { title: '个人信息', requiresAuth: true },
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/OrdersView.vue'),
    meta: { title: '我的预约', requiresAuth: true },
  },
  {
    path: '/bookings/:bookingId',
    name: 'booking-detail',
    component: () => import('@/views/BookingDetailView.vue'),
    props: true,
    meta: { title: '预约详情', requiresAuth: true },
  },
  {
    path: '/ai-assistant',
    name: 'ai-assistant',
    component: () => import('@/views/AiAssistantView.vue'),
    meta: { title: 'AI 智能预约助手', requiresAuth: true },
  },
  {
    path: '/terms',
    name: 'terms',
    component: () => import('@/views/TermsView.vue'),
    meta: { title: '服务条款' },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面不存在' },
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach((to) => {
  if (!to.meta.requiresAuth) {
    return true
  }
  if (useAuthStore(pinia).isLoggedIn) {
    return true
  }
  return { path: '/login', query: { redirect: to.fullPath } }
})

router.afterEach((to) => {
  const base = import.meta.env.VITE_APP_TITLE || 'KTV 预约'
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = pageTitle ? `${pageTitle} · ${base}` : base
})

export default router
