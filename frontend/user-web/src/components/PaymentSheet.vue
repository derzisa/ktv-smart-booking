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
    @update:show="(value: boolean) => { if (!cancelling) emit('update:show', value) }"
  >
    <div class="pay">
      <div class="pay__head">
        <span class="pay__title">模拟支付</span>
        <van-icon
          name="cross"
          class="pay__close"
          @click="onClose"
        />
      </div>

      <p
        v-if="payload"
        class="pay__amount"
      >
        {{ formatAmount(payload.payableAmount) }}
      </p>
      <p
        v-else
        class="pay__amount"
      >
        —
      </p>

      <p
        v-if="payload"
        class="pay__meta"
      >
        预约号 {{ payload.bookingNo }} · 订单 {{ payload.orderNo }}
      </p>

      <p
        class="pay__countdown"
        :class="{ 'pay__countdown--expired': expired }"
      >
        <template v-if="expired">
          支付窗口已关闭，请重新预定
        </template>
        <template v-else>
          请在 {{ countdown }} 内完成支付，超时订单自动关闭
        </template>
      </p>

      <div class="pay__actions">
        <van-button
          block
          plain
          :loading="cancelling"
          :disabled="paying || cancelling"
          @click="onCancel"
        >
          取消支付
        </van-button>
        <van-button
          block
          class="ktv-btn-brand"
          :loading="paying"
          :disabled="expired || cancelling"
          @click="onPay"
        >
          确认支付（模拟）
        </van-button>
      </div>

      <p class="pay__note">
        真实微信/支付宝支付不在 phase 1 范围，这里只调用模拟支付接口。
      </p>
    </div>
  </van-popup>
</template>

<style scoped>
.pay {
  padding: 16px 16px 20px;
}

.pay__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.pay__title {
  font-size: 15px;
  font-weight: 600;
}

.pay__close {
  color: var(--ktv-color-text-weak);
  font-size: 16px;
}

.pay__amount {
  margin: 16px 0 4px;
  font-size: 30px;
  font-weight: 700;
  color: var(--price-orange);
  text-align: center;
}

.pay__meta {
  margin: 0;
  color: var(--ktv-color-text-weak);
  font-size: 11px;
  text-align: center;
}

.pay__countdown {
  margin: 14px 0 0;
  padding: 8px 10px;
  border-radius: 8px;
  background: #f5f8f2;
  color: #3d6b2f;
  font-size: 12px;
  text-align: center;
}

.pay__countdown--expired {
  background: #fdeeee;
  color: #c0392b;
}

.pay__actions {
  display: flex;
  gap: 10px;
  margin-top: 16px;
}

.pay__actions :deep(.van-button) {
  flex: 1 1 0;
  min-width: 0;
}

.pay__note {
  margin: 12px 0 0;
  color: var(--ktv-color-text-weak);
  font-size: 11px;
  text-align: center;
}
</style>
