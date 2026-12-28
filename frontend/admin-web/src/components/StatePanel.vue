<script setup lang="ts">
interface Props {
  /** 页面四态：loading / empty / error / success（success 用默认插槽渲染内容） */
  state: 'loading' | 'empty' | 'error' | 'success'
  /** error 态展示的文案 */
  errorMessage: string
  /** empty 态文案，默认“暂无数据” */
  emptyText?: string
}

const props = withDefaults(defineProps<Props>(), { emptyText: '暂无数据' })

const emit = defineEmits<{ retry: [] }>()
</script>

<template>
  <el-skeleton
    v-if="state === 'loading'"
    :rows="3"
    animated
  />

  <div
    v-else-if="state === 'empty'"
    class="empty-state"
  >
    <svg
      class="empty-icon"
      viewBox="0 0 64 64"
      fill="none"
      aria-hidden="true"
    >
      <rect
        x="10"
        y="18"
        width="44"
        height="32"
        rx="6"
        fill="none"
        stroke="currentColor"
        stroke-width="1.5"
      />
      <path
        d="M10 26h44"
        stroke="currentColor"
        stroke-width="1.5"
      />
      <circle
        cx="17"
        cy="22"
        r="1.5"
        fill="currentColor"
      />
      <circle
        cx="22"
        cy="22"
        r="1.5"
        fill="currentColor"
      />
    </svg>
    <p class="empty-text">
      {{ props.emptyText }}
    </p>
    <el-button @click="emit('retry')">
      刷新
    </el-button>
  </div>

  <el-result
    v-else-if="state === 'error'"
    icon="error"
    title="加载失败"
    :sub-title="errorMessage"
  >
    <template #extra>
      <el-button @click="emit('retry')">
        重新加载
      </el-button>
    </template>
  </el-result>

  <slot v-else />
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 48px 0;
}

.empty-icon {
  width: 56px;
  height: 56px;
  color: var(--text-tertiary);
  opacity: 0.7;
}

.empty-text {
  margin: 12px 0 16px;
  font-size: 13px;
  color: var(--text-secondary);
}
</style>
