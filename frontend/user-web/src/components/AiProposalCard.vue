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
  padding: 14px 14px 14px 18px;
  border: 1px solid var(--line-2);
  border-radius: 18px;
  background: #fff;
  box-sizing: border-box;
  color: var(--t1);
  position: relative;
  overflow: hidden;
  font-family: var(--font);
  font-variant-numeric: tabular-nums;
}

.proposal::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  background: var(--primary);
}

.proposal--cancel::before,
.proposal[data-type="CANCEL"]::before {
  background: var(--danger);
}

.proposal--dead {
  border-color: var(--line);
}

.proposal--dead::before {
  background: var(--t4);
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
  height: 24px;
  padding: 0 9px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 800;
  white-space: nowrap;
}

.tag--book { background: var(--primary-soft); color: var(--primary-deep); }
.tag--cancel { background: var(--danger-soft); color: var(--danger); }
.tag--muted { background: #EEF0F7; color: var(--t3); }

.cd {
  margin-left: auto;
  font-size: 12px;
  line-height: 18px;
  color: var(--t2);
  text-align: right;
}

.cd b { font-family: var(--num); font-weight: 700; color: var(--t1); }
.cd .cd__num--warn { color: var(--accent-ink); }
.cd--danger { color: var(--danger); font-weight: 600; }
.cd--ok { color: var(--primary-deep); font-weight: 600; }
.cd--warn { color: var(--amber); font-weight: 600; }

.proposal__body { margin-top: 12px; }

.a-title {
  font-size: 16px;
  font-weight: 800;
  line-height: 1.3;
  color: var(--t1);
  word-break: break-word;
}

.a-sub {
  margin-top: 2px;
  font-size: 14px;
  line-height: 20px;
  color: var(--t2);
  word-break: break-word;
}

.a-rows {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--line-2);
}

.a-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  padding: 4px 0;
  font-size: 14px;
  line-height: 20px;
}

.a-row > span { flex: 0 0 auto; color: var(--t3); }
.a-row > b { font-weight: 600; color: var(--t1); text-align: right; word-break: break-word; }

.a-total {
  margin-top: 8px;
  padding-top: 10px;
  border-top: 1px dashed var(--line-2);
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.a-total > span { font-size: 14px; color: var(--t2); font-weight: 600; }
.a-total > strong { font-family: var(--num); font-size: 21px; font-weight: 700; color: var(--accent-ink); }

.chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 700;
  white-space: nowrap;
  box-sizing: border-box;
}

.chip--ok { background: var(--primary-soft); color: var(--primary-deep); }
.chip--warn { background: var(--amber-soft); color: var(--amber); }
.chip--muted { background: #EEF0F7; color: var(--t3); }

.proposal__btn {
  width: 100%;
  height: 46px;
  margin-top: 12px;
  border: 0;
  border-radius: 13px;
  font-size: 15px;
  font-weight: 700;
  font-family: inherit;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  letter-spacing: 0.2px;
  cursor: pointer;
}

.btn--primary { background: var(--primary); color: #fff; }
.btn--danger { background: var(--danger); color: #fff; }
.btn--disabled { background: #E6E8F3; color: #5F6588; cursor: not-allowed; }
.btn--loading { background: var(--primary-soft); color: var(--primary-deep); cursor: default; }

.spinner {
  width: 14px;
  height: 14px;
  border-radius: 50%;
  border: 2px solid currentColor;
  border-top-color: transparent;
  animation: proposal-spin 0.8s linear infinite;
}

@keyframes proposal-spin { to { transform: rotate(360deg); } }

.proposal__hint {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 16px;
  color: var(--t3);
  text-align: center;
}
</style>
