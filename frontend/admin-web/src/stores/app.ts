import { defineStore } from 'pinia'
import { ref } from 'vue'

// 全局只放跨页面共享的少量状态（AGENTS §7.3）
export const useAppStore = defineStore('app', () => {
  const appTitle = import.meta.env.VITE_APP_TITLE || 'KTV 管理端'
  const sidebarCollapsed = ref(false)

  function toggleSidebar(): void {
    sidebarCollapsed.value = !sidebarCollapsed.value
  }

  return { appTitle, sidebarCollapsed, toggleSidebar }
})
