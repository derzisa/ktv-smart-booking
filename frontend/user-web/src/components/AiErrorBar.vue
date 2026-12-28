<script setup lang="ts">
defineProps<{
  text: string
}>()

const emit = defineEmits<{
  (event: 'retry'): void
}>()
</script>

<template>
  <div class="ai-errorbar" role="alert">
    <span class="ai-errorbar__icon" aria-hidden="true">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"><path d="M12 6v8M12 18v.01" /></svg>
    </span>
    <span class="ai-errorbar__text">{{ text }}</span>
    <button type="button" class="ai-errorbar__retry" @click="emit('retry')">重试</button>
  </div>
</template>

<style scoped>
.ai-errorbar {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  min-height: 40px;
  padding: 6px 8px 6px 10px;
  background: #fff4f2;
  border: 1px solid #ffdada;
  border-radius: 12px;
  box-sizing: border-box;
}

.ai-errorbar__icon {
  flex: 0 0 18px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: #faddd8;
  color: #b42318;
  display: flex;
  align-items: center;
  justify-content: center;
}

.ai-errorbar__icon svg {
  width: 11px;
  height: 11px;
}

.ai-errorbar__text {
  flex: 1 1 auto;
  font-size: 13px;
  line-height: 18px;
  font-weight: 500;
  color: #b42318;
  word-break: break-word;
}

.ai-errorbar__retry {
  flex: 0 0 auto;
  height: 26px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid #f5c2bc;
  background: #fff;
  color: #b42318;
  font-size: 12px;
  font-weight: 600;
  font-family: inherit;
  cursor: pointer;
}
</style>
