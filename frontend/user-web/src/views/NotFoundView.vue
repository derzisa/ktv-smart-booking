<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

/**
 * 兜底页：路由表里的 catch-all
 * 说明：请求层 401 会跳到 /login，而登录页属于 M3，这里给出明确提示，避免看起来像"工程坏了"。
 */
const route = useRoute()

const isLoginRoute = computed(() => route.path === '/login')
const description = computed(() =>
  isLoginRoute.value ? '登录页尚未实现（M3 落地）' : '页面不存在',
)
const currentPath = computed(() => route.fullPath)
</script>

<template>
  <div class="ktv-page">
    <van-nav-bar title="提示" />
    <van-empty
      :image="isLoginRoute ? 'search' : 'error'"
      :description="description"
    >
      <p class="not-found__path">当前路径：{{ currentPath }}</p>
      <router-link to="/">
        <van-button
          round
          type="primary"
          size="small"
        >
          返回首页
        </van-button>
      </router-link>
    </van-empty>
  </div>
</template>

<style scoped>
.not-found__path {
  margin: 0 0 16px;
  color: var(--ktv-color-text-weak, #969799);
  font-size: 12px;
  word-break: break-all;
}
</style>
