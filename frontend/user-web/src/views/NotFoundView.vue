<script setup lang="ts">
import { useRouter } from 'vue-router'

/** 兜底页：明确提示并提供返回首页 */
const router = useRouter()
</script>

<template>
  <div class="ktv-page not-found">
    <header class="k-topbar">
      <span class="k-spacer" />
      <span class="k-topbar__title">提示</span>
      <span class="k-spacer" />
    </header>
    <div class="guide not-found__card">
      <span class="guide__ico" aria-hidden="true">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="6.5" /><path d="m16 16 4.5 4.5" /></svg>
      </span>
      <b>页面不存在</b>
      <p>当前地址无法访问，可返回首页继续使用</p>
      <button
        type="button"
        class="k-btn k-btn--primary k-btn--sm"
        @click="router.replace('/')"
      >
        返回首页
      </button>
    </div>
  </div>
</template>

<style scoped>
.not-found__card {
  margin: 24px 16px;
}
</style>
