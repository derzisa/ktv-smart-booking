<script setup lang="ts">
import { computed } from 'vue'

/**
 * 三态容器：加载中骨架 / 空数据引导 / 加载失败重试（props 与 retry 事件保持不变）
 */
const props = withDefaults(
  defineProps<{
    loading?: boolean
    error?: string
    empty?: boolean
    emptyText?: string
    rows?: number
  }>(),
  {
    loading: false,
    error: '',
    empty: false,
    emptyText: '暂无数据',
    rows: 3,
  },
)

const emit = defineEmits<{
  retry: []
}>()

const skeletonCards = computed(() => Math.max(1, Math.min(Math.ceil(props.rows / 2), 3)))
</script>

<template>
  <div class="page-state">
    <template v-if="props.loading">
      <div
        v-for="i in skeletonCards"
        :key="i"
        class="skel-card"
      >
        <div class="skel skel-card__thumb" />
        <div class="skel-card__lines">
          <div class="skel skel-card__line skel-card__line--1" />
          <div class="skel skel-card__line skel-card__line--2" />
          <div class="skel skel-card__line skel-card__line--3" />
        </div>
      </div>
    </template>

    <div
      v-else-if="props.error"
      class="err-panel"
    >
      <span class="err-panel__ico">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M12 7v6M12 16.5v.01" /><circle cx="12" cy="12" r="9" /></svg>
      </span>
      <b>加载失败</b>
      <p>{{ props.error }}</p>
      <button
        type="button"
        class="k-btn k-btn--primary k-btn--sm"
        @click="emit('retry')"
      >
        重试
      </button>
    </div>

    <div
      v-else-if="props.empty"
      class="guide"
    >
      <span class="guide__ico">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="6.5" /><path d="m16 16 4.5 4.5" /></svg>
      </span>
      <b>{{ props.emptyText }}</b>
      <slot name="empty-action" />
    </div>

    <slot v-else />
  </div>
</template>

<style scoped>
.page-state {
  min-height: 120px;
}

.skel-card {
  display: flex;
  gap: 12px;
  margin: 0 16px 10px;
  padding: 14px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 18px;
}

.page-state > .err-panel,
.page-state > .guide {
  margin: 12px 16px;
}

.skel-card__thumb {
  width: 58px;
  height: 58px;
  border-radius: 16px;
  flex: 0 0 58px;
}

.skel-card__lines {
  flex: 1;
  min-width: 0;
  padding-top: 2px;
}

.skel-card__line {
  height: 10px;
}

.skel-card__line--1 {
  width: 62%;
  height: 12px;
}

.skel-card__line--2 {
  width: 90%;
  margin-top: 9px;
}

.skel-card__line--3 {
  width: 48%;
  margin-top: 8px;
}
</style>
