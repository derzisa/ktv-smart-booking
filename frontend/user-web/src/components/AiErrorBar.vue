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
  min-height: 44px;
  padding: 6px 8px 6px 10px;
  background: var(--danger-soft);
  border: 1px solid #F6C9CD;
  border-radius: 14px;
  margin-bottom: 12px;
  box-sizing: border-box;
  font-family: var(--font);
}

.ai-errorbar__icon {
  flex: 0 0 20px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #F9D2D6;
  color: var(--danger);
  display: flex;
  align-items: center;
  justify-content: center;
}

.ai-errorbar__icon svg { width: 12px; height: 12px; }

.ai-errorbar__text { flex: 1 1 auto; font-size: 14px; line-height: 1.4; font-weight: 600; color: var(--danger); word-break: break-word; }

.ai-errorbar__retry {
  flex: 0 0 auto;
  min-height: 40px;
  height: 44px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid #F0B9BF;
  background: #fff;
  color: var(--danger);
  font-size: 13px;
  font-weight: 700;
  font-family: inherit;
}
</style>
