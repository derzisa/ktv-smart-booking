<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'

/**
 * AI 助手输入区（2026-12-24 追加约定）：
 * - 无 placeholder、无 0/500 计数、无免责小字；maxlength=500 静默限制
 * - 38×38 圆形按钮：空输入禁用灰 / 有输入品牌绿上箭头 / 思考中「方形停止」按钮（可点取消）
 * - 输入框自动增高到 4 行（max-height 96px）
 */
const props = defineProps<{
  modelValue: string
  thinking: boolean
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: string): void
  (event: 'send'): void
  (event: 'stop'): void
}>()

const textareaRef = ref<HTMLTextAreaElement | null>(null)
const canSend = computed(() => !props.thinking && props.modelValue.trim().length > 0)

async function resizeTextarea(): Promise<void> {
  await nextTick()
  const el = textareaRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(Math.max(el.scrollHeight, 40), 96)}px`
}

watch(() => props.modelValue, resizeTextarea)

function onInput(event: Event): void {
  const target = event.target as HTMLTextAreaElement
  emit('update:modelValue', target.value)
  void resizeTextarea()
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' && !event.shiftKey && !props.thinking) {
    event.preventDefault()
    if (canSend.value) emit('send')
  }
}
</script>

<template>
  <footer class="ai-composer" :class="{ 'ai-composer--thinking': thinking }">
    <div class="ai-composer__pill">
      <textarea
        ref="textareaRef"
        class="ai-composer__input"
        rows="1"
        maxlength="500"
        :value="modelValue"
        :disabled="thinking"
        aria-label="输入消息"
        @input="onInput"
        @keydown="onKeydown"
      />
    </div>
    <button
      v-if="thinking"
      type="button"
      class="ai-send ai-send--stop"
      aria-label="停止生成"
      title="停止生成"
      @click="emit('stop')"
    >
      <span class="ai-send__square" aria-hidden="true" />
    </button>
    <button
      v-else
      type="button"
      class="ai-send"
      :class="{ 'ai-send--disabled': !canSend }"
      :disabled="!canSend"
      aria-label="发送"
      @click="emit('send')"
    >
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 19V5.5M6 11.5 12 5.5l6 6" /></svg>
    </button>
  </footer>
</template>

<style scoped>
.ai-composer {
  flex: 0 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 10px 12px calc(14px + env(safe-area-inset-bottom));
  background: #fff;
  border-top: 1px solid var(--line);
  box-sizing: border-box;
  font-family: var(--font);
}

.ai-composer__pill {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 44px;
  max-height: 100px;
  border-radius: 22px;
  background: var(--surface-2);
  border: 1px solid var(--line);
  padding: 11px 16px;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  overflow: hidden;
}

.ai-composer__pill:focus-within {
  border-color: var(--primary);
  background: #fff;
  box-shadow: 0 0 0 3px var(--primary-soft);
}

.ai-composer__input {
  display: block;
  width: 100%;
  min-height: 22px;
  max-height: 78px;
  padding: 0;
  border: 0;
  outline: none;
  resize: none;
  background: transparent;
  color: var(--t1);
  font-size: 15px;
  line-height: 22px;
  font-family: inherit;
  box-sizing: border-box;
}

.ai-composer__input:disabled { color: var(--t3); }

.ai-send {
  flex: 0 0 44px;
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 0;
  padding: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--primary);
  color: #fff;
  cursor: pointer;
}

.ai-send svg { width: 20px; height: 20px; }
.ai-send--disabled { background: #E3E6F2; color: #9AA0BC; cursor: default; }
.ai-send--stop { background: var(--ink); color: #fff; cursor: pointer; }

.ai-send__square {
  width: 13px;
  height: 13px;
  border-radius: 3px;
  background: #fff;
}
</style>
