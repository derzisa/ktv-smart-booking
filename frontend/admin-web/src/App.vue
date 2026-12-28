<script setup lang="ts">
import { onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const authStore = useAuthStore()

const menuItems = [
  { path: '/stores', label: '门店管理', short: '门店' },
  { path: '/room-types', label: '包厢类型', short: '类型' },
  { path: '/rooms', label: '包厢管理', short: '包厢' },
  { path: '/packages', label: '套餐管理', short: '套餐' },
  { path: '/staff', label: '员工管理', short: '员工' },
  { path: '/customers', label: '顾客管理', short: '顾客' },
  { path: '/bookings', label: '预约记录', short: '预约' },
  { path: '/orders', label: '订单管理', short: '订单' },
  { path: '/device-events', label: '开门记录', short: '开门' }
]

onMounted(() => {
  if (authStore.isLoggedIn) {
    void authStore.loadProfile().catch(() => {
      // 401 已由 request.ts 统一处理跳登录
    })
  }
})

function handleLogout(): void {
  authStore.logout()
  void router.replace('/login')
}
</script>

<template>
  <router-view v-if="route.meta.public" />

  <el-container
    v-else
    class="app-shell"
  >
    <el-aside
      :width="appStore.sidebarCollapsed ? '64px' : '248px'"
      class="app-aside"
      :class="{ 'is-collapsed': appStore.sidebarCollapsed }"
    >
      <div class="app-logo">
        <div class="logo-pill">
          <template v-if="!appStore.sidebarCollapsed">
            <span class="logo-wordmark">KTV</span>
            <span class="logo-sub">管理端</span>
          </template>
          <span
            v-else
            class="logo-k"
          >K</span>
        </div>
      </div>

      <el-menu
        :default-active="route.path"
        :collapse="appStore.sidebarCollapsed"
        :collapse-transition="false"
        router
        class="app-menu"
      >
        <el-menu-item
          v-for="item in menuItems"
          :key="item.path"
          :index="item.path"
        >
          <div class="menu-label">
            {{ appStore.sidebarCollapsed ? item.short : item.label }}
          </div>
        </el-menu-item>
      </el-menu>

      <div
        v-if="!appStore.sidebarCollapsed"
        class="app-aside-foot"
      >
        <span class="app-version">v0.1.0</span>
      </div>
    </el-aside>

    <el-container class="app-body">
      <el-header class="app-header">
        <div class="app-header-left">
          <el-button
            text
            class="collapse-toggle"
            @click="appStore.toggleSidebar()"
          >
            {{ appStore.sidebarCollapsed ? '展开' : '收起' }}
          </el-button>
          <div class="app-breadcrumb">
            <span class="app-crumb-root">管理端</span>
            <span class="app-crumb-sep">/</span>
            <span class="app-page-title">{{ route.meta.title ?? appStore.appTitle }}</span>
          </div>
        </div>

        <div class="app-header-right">
          <!-- 权限仅做展示占位：真实 role / storeId 数据范围校验由后端兜底（AGENTS §7.5） -->
          <el-tag
            type="info"
            effect="light"
            round
          >
            {{ authStore.roleLabel }}
          </el-tag>
          <el-button
            text
            @click="handleLogout"
          >
            退出登录
          </el-button>
        </div>
      </el-header>

      <el-main class="app-main">
        <el-config-provider :locale="zhCn">
          <router-view />
        </el-config-provider>
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.app-shell {
  height: 100%;
  background: var(--bg-page);
}

.app-aside {
  display: flex;
  flex-direction: column;
  background: var(--bg-sidebar);
  border-right: 1px solid var(--border);
  transition: width 180ms ease-out;
  overflow: hidden;
}

.app-logo {
  display: flex;
  align-items: center;
  height: 72px;
  padding: 0 28px;
  white-space: nowrap;
}

.logo-pill {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 6px 14px;
  border: 1px solid var(--border);
  border-radius: 980px;
  background: var(--bg-page);
}

.app-aside.is-collapsed .app-logo {
  justify-content: center;
  padding: 0;
}

.app-aside.is-collapsed .logo-pill {
  width: 38px;
  height: 38px;
  padding: 0;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
}

.logo-wordmark {
  font-family: 'Instrument Sans', 'Microsoft YaHei', sans-serif;
  font-size: 17px;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.logo-sub {
  font-size: 12px;
  font-weight: 400;
  color: var(--text-secondary);
}

.logo-k {
  font-family: 'Instrument Sans', sans-serif;
  font-size: 20px;
  font-weight: 600;
  line-height: 1;
  color: transparent;
  -webkit-text-stroke: 1px var(--text-secondary);
}

.app-menu {
  flex: 1;
  border-right: none;
  padding: 8px 12px;
  background: transparent;
}

.app-menu :deep(.el-menu-item) {
  position: relative;
  height: 44px;
  line-height: 44px;
  margin: 6px 0;
  padding: 0 20px;
  border: 1px solid transparent;
  border-radius: 10px;
  color: var(--text-secondary);
  font-size: 15px;
}

.app-menu :deep(.el-menu-item:hover) {
  background: var(--bg-page);
}

.app-menu :deep(.el-menu-item.is-active) {
  background: var(--bg-page);
  border-color: rgba(0, 113, 227, 0.18);
  color: var(--accent);
  font-weight: 500;
}

.app-menu :deep(.el-menu-item.is-active::before) {
  content: '';
  position: absolute;
  top: 10px;
  bottom: 10px;
  left: 0;
  width: 2px;
  border-radius: 2px;
  background: var(--accent);
}

.app-menu.el-menu--collapse :deep(.el-menu-item) {
  justify-content: center;
  padding: 0;
}

.app-menu.el-menu--collapse :deep(.menu-label) {
  font-size: 15px;
}

.app-aside-foot {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding: 16px 24px 20px;
}

.collapse-toggle {
  color: var(--text-secondary);
  font-size: 13px;
}

.app-version {
  color: var(--text-tertiary);
  font-size: 12px;
}

.app-body {
  min-width: 0;
}

.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  padding: 0 var(--space-4);
  background: var(--bg-card);
  border-bottom: 1px solid var(--border);
}

.app-header-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.app-breadcrumb {
  display: flex;
  align-items: center;
  gap: 8px;
}

.app-crumb-root,
.app-crumb-sep {
  color: var(--text-tertiary);
  font-size: 14px;
}

.app-page-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
}

.app-header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.app-main {
  min-width: 0;
  padding: 40px;
  overflow-x: hidden;
  background: var(--bg-page);
}
</style>
