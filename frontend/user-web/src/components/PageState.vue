<script setup lang="ts">
/**
 * 三态容器（AGENTS §7.4：加载中 / 空数据 / 加载失败都必须处理）
 * 用法：包住列表内容，把 loading / error / empty 三个状态交给它，
 * 数据正常时默认插槽才渲染。失败态提供"重试"事件，由调用方重新拉数据。
 */
interface Props {
  /** 是否加载中 */
  loading?: boolean
  /** 错误文案，非空即视为失败态 */
  error?: string
  /** 是否空数据（调用方判断，通常为「请求成功且列表长度为 0」） */
  empty?: boolean
  /** 空数据文案 */
  emptyText?: string
  /** 骨架屏行数 */
  rows?: number
}

const props = withDefaults(defineProps<Props>(), {
  loading: false,
  error: '',
  empty: false,
  emptyText: '暂无数据',
  rows: 3,
})

const emit = defineEmits<{
  retry: []
}>()
</script>

<template>
  <div class="page-state">
    <van-skeleton
      v-if="props.loading"
      :row="props.rows"
      row-width="100%, 100%, 60%"
      class="page-state__skeleton"
    />

    <van-empty
      v-else-if="props.error"
      image="error"
      :description="props.error"
    >
      <van-button
        round
        size="small"
        type="primary"
        class="page-state__retry"
        @click="emit('retry')"
      >
        重试
      </van-button>
    </van-empty>

    <van-empty
      v-else-if="props.empty"
      image="search"
      :description="props.emptyText"
    />

    <slot v-else />
  </div>
</template>

<style scoped>
.page-state {
  min-height: 120px;
}

.page-state__skeleton {
  padding: 16px;
  background: #fff;
  border-radius: var(--ktv-radius, 8px);
}

.page-state__retry {
  width: 96px;
}
</style>
