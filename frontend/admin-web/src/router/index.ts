import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'

import { getToken } from '@/utils/auth'

// 视图全部懒加载：避免 router <- request <- view 的循环依赖
const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/stores',
    name: 'stores',
    component: () => import('@/views/StoreListView.vue'),
    meta: { title: '门店管理' }
  },
  {
    path: '/room-types',
    name: 'room-types',
    component: () => import('@/views/RoomTypeListView.vue'),
    meta: { title: '包厢类型' }
  },
  {
    path: '/rooms',
    name: 'rooms',
    component: () => import('@/views/RoomListView.vue'),
    meta: { title: '包厢管理' }
  },
  {
    path: '/packages',
    name: 'packages',
    component: () => import('@/views/PackageListView.vue'),
    meta: { title: '套餐管理' }
  },
  {
    path: '/staff',
    name: 'staff',
    component: () => import('@/views/StaffListView.vue'),
    meta: { title: '员工管理' }
  },
  {
    path: '/customers',
    name: 'customers',
    component: () => import('@/views/CustomerListView.vue'),
    meta: { title: '顾客管理' }
  },
  {
    path: '/bookings',
    name: 'bookings',
    component: () => import('@/views/BookingListView.vue'),
    meta: { title: '预约记录' }
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/OrderListView.vue'),
    meta: { title: '订单管理' }
  },
  {
    path: '/device-events',
    name: 'device-events',
    component: () => import('@/views/DeviceEventListView.vue'),
    meta: { title: '开门记录' }
  },
  {
    path: '/',
    redirect: '/stores'
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/stores'
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes
})

// 登录守卫：只做展示层跳转，真实权限由后端兜底
router.beforeEach((to) => {
  const token = getToken()
  if (to.meta.public) {
    return token && to.path === '/login' ? '/stores' : true
  }
  if (!token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  return true
})

router.afterEach((to) => {
  const appTitle = import.meta.env.VITE_APP_TITLE || 'KTV 管理端'
  document.title = to.meta.title ? `${to.meta.title} · ${appTitle}` : appTitle
})

export default router
