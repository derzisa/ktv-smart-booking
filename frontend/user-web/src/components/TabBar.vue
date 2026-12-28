<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

/** 底部三 Tab：首页 / 门店 / 我的（路由与跳转逻辑不变，仅视觉换为 Night Signal） */
const route = useRoute()
const router = useRouter()

const active = computed(() => {
  if (route.path === '/stores' || route.path.startsWith('/stores/')) {
    return '/stores'
  }
  if (route.path === '/mine' || route.path === '/orders') {
    return '/mine'
  }
  return '/'
})

function go(path: string): void {
  if (route.path !== path) {
    void router.push(path)
  }
}
</script>

<template>
  <div class="k-tabbar-holder">
    <nav class="k-tabbar" aria-label="主导航">
      <button
        type="button"
        class="k-tab"
        :class="{ 'is-active': active === '/' }"
        @click="go('/')"
      >
        <span class="k-tab__ico">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M4 10.5 12 4l8 6.5V20a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1v-9.5Z" /></svg>
        </span>
        首页
      </button>
      <button
        type="button"
        class="k-tab"
        :class="{ 'is-active': active === '/stores' }"
        @click="go('/stores')"
      >
        <span class="k-tab__ico">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M4 9.5 5.5 4h13L20 9.5M4 9.5v10a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-10M4 9.5a2.7 2.7 0 0 0 5.3 0 2.7 2.7 0 0 0 5.4 0 2.7 2.7 0 0 0 5.3 0M9.5 20.5V15h5v5.5" /></svg>
        </span>
        门店
      </button>
      <button
        type="button"
        class="k-tab"
        :class="{ 'is-active': active === '/mine' }"
        @click="go('/mine')"
      >
        <span class="k-tab__ico">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8" r="3.6" /><path d="M4.5 20a7.5 7.5 0 0 1 15 0" /></svg>
        </span>
        我的
      </button>
    </nav>
  </div>
</template>

<style scoped>
.k-tabbar-holder {
  height: calc(66px + env(safe-area-inset-bottom));
}

.k-tabbar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 30;
  height: calc(66px + env(safe-area-inset-bottom));
  padding: 6px 10px calc(10px + env(safe-area-inset-bottom));
  background: #fff;
  border-top: 1px solid var(--line);
  display: flex;
  align-items: center;
}

.k-tab {
  flex: 1;
  height: 48px;
  border: 0;
  background: transparent;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  color: var(--t3);
  font-size: 12px;
  font-weight: 600;
  padding: 0;
}

.k-tab svg {
  width: 21px;
  height: 21px;
}

.k-tab__ico {
  width: 44px;
  height: 26px;
  border-radius: 999px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.k-tab.is-active {
  color: var(--primary-deep);
  font-weight: 700;
}

.k-tab.is-active .k-tab__ico {
  background: var(--primary-soft);
}
</style>
