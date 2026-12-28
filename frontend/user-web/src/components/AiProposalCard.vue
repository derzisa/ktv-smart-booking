<script setup lang="ts">
import { computed } from 'vue'
import { formatAmount, formatDateTime, formatDuration } from '@/utils/format'
import type { AiProposal } from '@/types/ai'

/**
 * AI 确认卡片：只渲染服务端结构化 proposal（BOOK / CANCEL），不解析 reply 文本。
 * props / emits / 确认禁用与倒计时逻辑见本文件。
 */
const props = defineProps<{
  proposal: AiProposal
  nowMs: number
  confirming: boolean
  disabled: boolean
  statusLabel?: string
}>()

const emit = defineEmits<{
  (event: 'confirm', proposal: AiProposal): void
}>()

const expiresMs = computed(() => Date.parse(props.proposal.expiresAt))
const expired = computed(
  () => !Number.isFinite(expiresMs.value) || expiresMs.value <= props.nowMs,
)

const remainSeconds = computed(() =>
  Math.max(0, Math.ceil((expiresMs.value - props.nowMs) / 1000)),
)

const countdown = computed(() => {
  const total = remainSeconds.value
  const minutes = Math.floor(total / 60)
  const seconds = total % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
})

const hasTerminal = computed(() => Boolean(props.statusLabel) || expired.value)

const isWarnTerminal = computed(
  () =>
    Boolean(props.statusLabel?.includes('处理中')) ||
    Boolean(props.statusLabel?.includes('稍后到「我的预约」查看')),
)

const isDead = computed(
  () =>
    hasTerminal.value &&
    !props.statusLabel?.includes('已确认，请完成支付') &&
    !props.statusLabel?.includes('已支付') &&
    props.statusLabel !== '已取消' &&
    !isWarnTerminal.value,
)

const statusText = computed(() => {
  if (props.statusLabel) return props.statusLabel
  if (expired.value) return '已失效，请重新询问'
  return ''
})

const statusClass = computed(() => {
  if (isWarnTerminal.value) return 'cd--warn'
  if (isDead.value) return 'cd--danger'
  if (hasTerminal.value) return 'cd--ok'
  return ''
})

const canConfirm = computed(() => !expired.value && !props.disabled && !props.confirming)

const buttonText = computed(() => {
  if (props.confirming) {
    return props.proposal.type === 'BOOK' ? '确认中…' : '取消中…'
  }
  if (props.statusLabel) {
    const s = props.statusLabel
    if (s.includes('已支付')) return '已支付'
    if (s.includes('已确认')) return '已确认'
    if (s === '已取消') return '已取消'
    if (isWarnTerminal.value) return '处理中'
    return '已失效'
  }
  if (expired.value) return '已失效'
  return props.proposal.type === 'BOOK' ? '确认预约' : '确认取消'
})

const buttonClass = computed(() => {
  if (props.confirming) return 'btn--loading'
  if (!canConfirm.value) return 'btn--disabled'
  return props.proposal.type === 'BOOK' ? 'btn--primary' : 'btn--danger'
})

function shortDateTime(value: string): string {
  const full = formatDateTime(value)
  if (!full || full.startsWith('Invalid')) return '—'
  return `${Number(full.slice(5, 7))}月${Number(full.slice(8, 10))}日 ${full.slice(11, 16)}`
}

function shortRange(start: string, end: string): string {
  const s = shortDateTime(start)
  const e = shortDateTime(end)
  const endPart = e.includes(' ') ? e.split(' ')[1] : e
  return s !== '—' ? `${s}–${endPart}` : '—'
}

const cancelStatusChip = computed(() => {
  if (props.proposal.type !== 'CANCEL') return null
  switch (props.proposal.summary.bookingStatus) {
    case 'PENDING_PAYMENT':
      return { label: '待支付', cls: 'chip--warn' }
    case 'CONFIRMED':
      return { label: '已确认', cls: 'chip--ok' }
    case 'IN_USE':
      return { label: '使用中', cls: 'chip--ok' }
    default:
      return { label: props.proposal.summary.bookingStatus || '未知', cls: 'chip--muted' }
  }
})

function onConfirm(): void {
  if (!canConfirm.value) return
  emit('confirm', props.proposal)
}
</script>

<template>
  <section
    class="proposal"
    :class="{ 'proposal--dead': isDead }"
    :data-type="proposal.type"
  >
    <header class="proposal__head">
      <span
        class="proposal__tag"
        :class="hasTerminal ? 'tag--muted' : proposal.type === 'BOOK' ? 'tag--book' : 'tag--cancel'"
      >
        {{ proposal.type === 'BOOK' ? '预约确认' : '取消确认' }}
      </span>
      <span class="cd" :class="statusClass">
        <template v-if="!statusText">确认有效期剩 <b :class="{ 'cd__num--warn': remainSeconds <= 60 }">{{ countdown }}</b></template>
        <template v-else>{{ statusText }}</template>
      </span>
    </header>

    <div v-if="proposal.type === 'BOOK'" class="proposal__body">
      <div class="a-title">{{ proposal.summary.storeName }}</div>
      <div class="a-sub">{{ proposal.summary.roomName }} · {{ proposal.summary.roomTypeName }}</div>
      <div class="a-rows">
        <div class="a-row"><span>套餐</span><b>{{ proposal.summary.setMealName }}</b></div>
        <div class="a-row"><span>时间</span><b>{{ shortRange(proposal.summary.startTime, proposal.summary.endTime) }}</b></div>
        <div class="a-row"><span>时长</span><b>{{ formatDuration(proposal.summary.durationMinutes) }}</b></div>
      </div>
      <div class="a-total">
        <span>预估金额</span>
        <strong>{{ formatAmount(proposal.summary.payableAmount) }}</strong>
      </div>
    </div>

    <div v-else class="proposal__body">
      <div class="a-title">{{ proposal.summary.storeName }}</div>
      <div class="a-sub">{{ proposal.summary.roomName }}</div>
      <div class="a-rows">
        <div class="a-row"><span>预约号</span><b>{{ proposal.summary.bookingNo }}</b></div>
        <div class="a-row"><span>开始时间</span><b>{{ shortDateTime(proposal.summary.startTime) }}</b></div>
        <div class="a-row">
          <span>当前状态</span>
          <b v-if="cancelStatusChip"><span class="chip" :class="cancelStatusChip.cls">{{ cancelStatusChip.label }}</span></b>
        </div>
      </div>
    </div>

    <button
      type="button"
      class="proposal__btn"
      :class="buttonClass"
      :disabled="!canConfirm"
      @click="onConfirm"
    >
      <span v-if="confirming" class="spinner" aria-hidden="true" />
      {{ buttonText }}
    </button>
    <p v-if="!hasTerminal" class="proposal__hint">
      {{ proposal.type === 'BOOK' ? '确认后才会创建预约并进入支付' : '确认前该预约仍然有效，取消后不可恢复' }}
    </p>
  </section>
</template>

<style scoped>
.proposal {
  width: 100%;
  margin-top: 8px;
  padding: 12px 14px;
  border: 1px solid #cfe9c7;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.03);
  box-sizing: border-box;
  color: #1f2329;
  font-variant-numeric: tabular-nums;
}

.proposal--dead {
  border-color: #e9ecef;
}

.proposal--dead .proposal__body {
  opacity: 0.55;
}

.proposal__head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.proposal__tag {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 9px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
}

.tag--book {
  background: #eaf7e4;
  color: #2f7a2c;
}

.tag--cancel {
  background: #fff1f0;
  color: #c0392b;
}

.tag--muted {
  background: #f1f3f5;
  color: #8a8f99;
}

.cd {
  margin-left: auto;
  font-size: 12px;
  line-height: 18px;
  color: #5f6670;
  text-align: right;
}

.cd b {
  font-weight: 600;
  color: #1f2329;
}

.cd .cd__num--warn {
  color: #b45309;
}

.cd--danger,
.cd--danger b {
  color: #c0392b;
  font-weight: 500;
}

.cd--ok {
  color: #2f7a2c;
  font-weight: 500;
}

.cd--warn {
  color: #b45309;
  font-weight: 500;
}

.proposal__body {
  margin-top: 10px;
}

.a-title {
  font-size: 16px;
  font-weight: 600;
  line-height: 22px;
  color: #1f2329;
  word-break: break-word;
}

.a-sub {
  margin-top: 2px;
  font-size: 13px;
  line-height: 18px;
  color: #5f6670;
  word-break: break-word;
}

.a-rows {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid #f2f4f6;
}

.a-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  padding: 4px 0;
  font-size: 13px;
  line-height: 18px;
}

.a-row > span {
  flex: 0 0 auto;
  color: #8a8f99;
}

.a-row > b {
  font-weight: 500;
  color: #1f2329;
  text-align: right;
  word-break: break-word;
}

.a-total {
  margin-top: 6px;
  padding-top: 10px;
  border-top: 1px solid #f2f4f6;
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.a-total > span {
  font-size: 13px;
  color: #5f6670;
}

.a-total > strong {
  font-size: 18px;
  line-height: 24px;
  font-weight: 700;
  color: #ff7a00;
}

.chip {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
  white-space: nowrap;
}

.chip--ok {
  background: #eaf7e4;
  color: #2f7a2c;
}

.chip--warn {
  background: #fff4e5;
  color: #b45309;
}

.chip--muted {
  background: #f1f3f5;
  color: #8a8f99;
}

.proposal__btn {
  width: 100%;
  height: 44px;
  margin-top: 12px;
  border: 0;
  border-radius: 12px;
  font-size: 15px;
  font-weight: 600;
  font-family: inherit;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  cursor: pointer;
}

.btn--primary {
  background: #4ec24b;
  color: #fff;
}

.btn--primary:active:not(:disabled) {
  background: #43ad41;
}

.btn--danger {
  background: #fff1f0;
  color: #c0392b;
  box-shadow: inset 0 0 0 1px #ffd5cf;
}

.btn--disabled {
  background: #e9ecef;
  color: #a3a9b1;
  cursor: not-allowed;
}

.btn--loading {
  background: #eaf7e4;
  color: #2f7a2c;
  cursor: default;
}

.spinner {
  width: 14px;
  height: 14px;
  border-radius: 50%;
  border: 2px solid currentColor;
  border-top-color: transparent;
  animation: proposal-spin 0.8s linear infinite;
}

@keyframes proposal-spin {
  to {
    transform: rotate(360deg);
  }
}

.proposal__hint {
  margin: 8px 0 0;
  font-size: 11px;
  line-height: 16px;
  color: #8a8f99;
  text-align: center;
}
</style>
