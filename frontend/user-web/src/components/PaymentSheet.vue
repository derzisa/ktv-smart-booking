<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { showToast } from 'vant'
import dayjs from 'dayjs'
import { cancelBooking, payOrder } from '@/api/booking'
import { ApiError, getErrorMessage } from '@/utils/request'
import { formatAmount } from '@/utils/format'
import type { BookingCreatedVO } from '@/types/booking'

/**
 * 模拟支付半屏（契约 §4：创建成功后弹出，取消回预定页，显示 expiresAt 倒计时）
 * 支付金额以服务端为准：这里只展示创建返回的 payableAmount，调 pay 不传金额。
 */
const props = defineProps<{
  show: boolean
  payload: BookingCreatedVO | null
}>()

const emit = defineEmits<{
  (event: 'update:show', value: boolean): void
  (event: 'paid', orderId: string): void
  (event: 'cancelled', bookingId: string): void
}>()

const paying = ref(false)
const cancelling = ref(false)
const remainSeconds = ref(0)
let timer: ReturnType<typeof setInterval> | null = null

function stopTimer(): void {
  if (timer !== null) {
    clearInterval(timer)
    timer = null
  }
}

function tick(): void {
  if (!props.payload) {
    remainSeconds.value = 0
    return
  }
  const diff = dayjs(props.payload.expiresAt).diff(dayjs(), 'second')
  remainSeconds.value = Math.max(diff, 0)
  if (remainSeconds.value === 0) {
    stopTimer()
  }
}

watch(
  () => [props.show, props.payload?.expiresAt] as const,
  ([visible]) => {
    stopTimer()
    if (visible && props.payload) {
      tick()
      timer = setInterval(tick, 1000)
    }
  },
  { immediate: true },
)

onBeforeUnmount(stopTimer)

const countdown = computed(() => {
  const total = remainSeconds.value
  const minutes = Math.floor(total / 60)
  const seconds = total % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
})

const expired = computed(() => remainSeconds.value <= 0)

function close(): void {
  stopTimer()
  emit('update:show', false)
}

/** 右上角 X / 遮罩：只关闭，不取消预约 */
function onClose(): void {
  if (!cancelling.value) {
    close()
  }
}

async function onCancel(): Promise<void> {
  if (!props.payload || cancelling.value || paying.value) {
    return
  }
  cancelling.value = true
  try {
    await cancelBooking(props.payload.bookingId)
    showToast('已取消预约')
    emit('cancelled', props.payload.bookingId)
    close()
  } catch (error) {
    if (error instanceof ApiError && error.code === 40902) {
      // 已超时/已取消：关闭并刷新，不提示虚假成功
      emit('cancelled', props.payload.bookingId)
      close()
      return
    }
    showToast(getErrorMessage(error))
  } finally {
    cancelling.value = false
  }
}

async function onPay(): Promise<void> {
  if (!props.payload || cancelling.value) {
    return
  }
  if (expired.value) {
    showToast('订单已超时，请重新预定')
    close()
    return
  }

  paying.value = true
  try {
    await payOrder(props.payload.orderId)
    showToast('支付成功')
    emit('paid', props.payload.orderId)
    close()
  } catch (error) {
    showToast(getErrorMessage(error))
  } finally {
    paying.value = false
  }
}
</script>
<template>
  <van-popup
    :show="show"
    position="bottom"
    round
    :style="{ paddingBottom: 'env(safe-area-inset-bottom)' }"
    :overlay-style="{ background: 'rgba(11, 14, 36, 0.52)' }"
    @update:show="(value: boolean) => { if (!cancelling) emit('update:show', value) }"
  >
    <div class="pay">
      <div class="pay-head">
        <span>模拟支付</span>
        <button
          type="button"
          class="k-iconbtn pay-close"
          aria-label="关闭"
          @click="onClose"
        >
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M6 6l12 12M18 6 6 18" /></svg>
        </button>
      </div>

      <div class="pay-amount">
        <template v-if="payload">{{ formatAmount(payload.payableAmount) }}</template>
        <template v-else>—</template>
      </div>

      <div
        v-if="payload"
        class="pay-meta"
      >
        <span>预约号 {{ payload.bookingNo }}</span>
        <span>订单 {{ payload.orderNo }}</span>
      </div>

      <div
        class="pay-cd"
        :class="{ 'pay-cd--expired': expired }"
      >
        <template v-if="expired">
          支付窗口已关闭，请重新预定
        </template>
        <template v-else>
          请在 <b>{{ countdown }}</b> 内完成支付，超时订单自动关闭
        </template>
      </div>

      <div class="pay-acts">
        <button
          type="button"
          class="k-btn k-btn--ghost"
          :disabled="paying || cancelling"
          @click="onCancel"
        >
          <span
            v-if="cancelling"
            class="spinner"
          />
          {{ cancelling ? '取消中…' : '取消支付' }}
        </button>
        <button
          type="button"
          class="k-btn k-btn--primary pay-confirm"
          :disabled="expired || cancelling || paying"
          @click="onPay"
        >
          <span
            v-if="paying"
            class="spinner"
          />
          {{ paying ? '支付中…' : '确认支付（模拟）' }}
        </button>
      </div>

      <p class="pay-note">
        真实微信/支付宝支付不在 phase 1 范围，这里只调用模拟支付接口。
      </p>
    </div>
  </van-popup>
</template>

<style scoped>
.pay {
  padding: 14px 20px 24px;
}

.pay-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.pay-head > span {
  font-size: 16px;
  font-weight: 800;
  color: var(--t1);
}

.pay-close {
  margin-right: -10px;
}

.pay-amount {
  margin-top: 6px;
  font-family: var(--num);
  font-size: 42px;
  font-weight: 700;
  color: var(--accent-ink);
  text-align: center;
  letter-spacing: 0.5px;
  line-height: 1.15;
}

.pay-meta {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: center;
  font-size: 12px;
  color: var(--t3);
  font-family: var(--num);
}

.pay-cd {
  margin-top: 14px;
  min-height: 46px;
  padding: 12px;
  border-radius: 14px;
  background: var(--surface-2);
  border: 1px solid var(--line);
  color: var(--t2);
  font-size: 13px;
  text-align: center;
  line-height: 1.5;
}

.pay-cd b {
  font-family: var(--num);
  font-weight: 700;
  color: var(--t1);
  font-size: 14px;
}

.pay-cd--expired {
  background: var(--danger-soft);
  border-color: #F6C9CD;
  color: var(--danger);
  font-weight: 700;
}

.pay-acts {
  display: flex;
  gap: 10px;
  margin-top: 14px;
}

.pay-acts .k-btn {
  flex: 1 1 0;
  min-width: 0;
}

.pay-acts .pay-confirm {
  flex: 1.25;
}

.pay-note {
  margin: 12px 0 0;
  font-size: 12px;
  color: var(--t3);
  text-align: center;
  line-height: 1.6;
}
</style>
