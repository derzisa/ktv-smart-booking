<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import TabBar from '@/components/TabBar.vue'

// Tab 只在带 meta.tab 的三个页面出现；详情/预定/登录/订单页不挂
const route = useRoute()
const showTab = computed(() => route.meta.tab === true)
</script>

<template>
  <router-view />
  <TabBar v-if="showTab" />
</template>
