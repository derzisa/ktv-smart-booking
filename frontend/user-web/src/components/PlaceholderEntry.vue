<script setup lang="ts">
import { showToast } from 'vant'

/**
 * 未实现功能的统一占位（§4.6 第 2 条）
 * 保留原型版式与位置，整体灰显，点击只提示「暂未开放」，不跳任何路由。
 */
withDefaults(
  defineProps<{
    label: string
    icon?: string
    /** card=方形卡片  icon=圆形图标入口  row=整行条目 */
    shape?: 'card' | 'icon' | 'row'
    /** 副标题（可选），同样灰显 */
    sub?: string
  }>(),
  { shape: 'card', icon: '', sub: '' },
)

function onTap(): void {
  showToast('暂未开放')
}
</script>

<template>
  <button
    type="button"
    class="ph"
    :class="[`ph--${shape}`]"
    @click="onTap"
  >
    <van-icon
      v-if="icon"
      :name="icon"
      class="ph__icon"
    />
    <span class="ph__text">
      <span class="ph__label">{{ label }}</span>
      <span
        v-if="sub"
        class="ph__sub"
      >{{ sub }}</span>
    </span>
  </button>
</template>

<style scoped>
.ph {
  border: none;
  background: var(--page-bg);
  color: #b0b5bd;
  cursor: default;
  display: flex;
  align-items: center;
  gap: 8px;
}

.ph--card {
  flex-direction: column;
  justify-content: center;
  gap: 6px;
  padding: 14px 10px;
  border-radius: 14px;
  font-size: 13px;
}

.ph--icon {
  flex-direction: column;
  gap: 6px;
  padding: 10px 4px;
  border-radius: 12px;
  font-size: 12px;
  background: transparent;
}

.ph--row {
  width: 100%;
  padding: 14px 16px;
  border-radius: 14px;
  font-size: 14px;
}

.ph__icon {
  font-size: 22px;
  color: #c3c8cf;
}

.ph__text {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.ph--row .ph__text {
  align-items: flex-start;
}

.ph__label {
  white-space: nowrap;
}

.ph__sub {
  font-size: 11px;
  color: #c3c8cf;
}
</style>
