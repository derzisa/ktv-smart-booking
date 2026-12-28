<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

/** 底部 Tab（user-web-spec §2：只保留 首页 / 门店 / 我的） */
const route = useRoute()

const active = computed(() => {
  if (route.path === '/stores' || route.path.startsWith('/stores/')) {
    return '/stores'
  }
  if (route.path === '/mine' || route.path === '/orders') {
    return '/mine'
  }
  return '/'
})
</script>

<template>
  <van-tabbar
    :model-value="active"
    fixed
    placeholder
    safe-area-inset-bottom
    active-color="var(--brand-green-deep)"
  >
    <van-tabbar-item
      name="/"
      to="/"
      icon="wap-home-o"
    >
      首页
    </van-tabbar-item>
    <van-tabbar-item
      name="/stores"
      to="/stores"
      icon="shop-o"
    >
      门店
    </van-tabbar-item>
    <van-tabbar-item
      name="/mine"
      to="/mine"
      icon="user-o"
    >
      我的
    </van-tabbar-item>
  </van-tabbar>
</template>
