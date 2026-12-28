<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import PageState from '@/components/PageState.vue'
import { cancelBooking, getMyBooking } from '@/api/booking'
import { getErrorMessage } from '@/utils/request'
import { formatAmount, formatDateTime, formatDuration } from '@/utils/format'
import type { BookingStatus, BookingVO } from '@/types/booking'

/** 预约详情（GET /api/bookings/{id}；可取消时支持取消） */
const props = defineProps<{ bookingId: string }>()

const router = useRouter()
const booking = ref<BookingVO | null>(null)
const loading = ref(false)
const errorMessage = ref('')

const STATUS_TEXT: Record<BookingStatus, string> = {
  PENDING_PAYMENT: '待支付',
  CONFIRMED: '待使用',
  IN_USE: '使用中',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  EXPIRED: '已超时',
}

const canCancel = computed(
  () =>
    booking.value?.bookingStatus === 'PENDING_PAYMENT' ||
    booking.value?.bookingStatus === 'CONFIRMED',
)

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    booking.value = await getMyBooking(props.bookingId)
  } catch (error) {
    booking.value = null
    errorMessage.value = getErrorMessage(error)
  } finally {
    loading.value = false
  }
}

async function onCancel(): Promise<void> {
  if (!booking.value) {
    return
  }
  try {
    await showConfirmDialog({
      title: '取消预约',
      message: '确定取消这条预约？取消后时段会被释放。',
      confirmButtonText: '取消预约',
      cancelButtonText: '再想想',
    })
  } catch {
    return
  }
  try {
    await cancelBooking(booking.value.bookingId)
    showToast('已取消')
    await load()
  } catch (error) {
    showToast(getErrorMessage(error))
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="ktv-page detail">
    <van-nav-bar
      title="预约详情"
      left-arrow
      @click-left="router.back()"
    />

    <PageState
      :loading="loading"
      :error="errorMessage"
      @retry="load"
    >
      <section
        v-if="booking"
        class="card ktv-card"
      >
        <div class="card__row">
          <span class="card__label">状态</span>
          <span class="card__value">{{ STATUS_TEXT[booking.bookingStatus] }}</span>
        </div>
        <div class="card__row">
          <span class="card__label">门店</span>
          <span class="card__value">{{ booking.storeName }}</span>
        </div>
        <div class="card__row">
          <span class="card__label">包厢</span>
          <span class="card__value">{{ booking.roomName }}（{{ booking.roomTypeName }}）</span>
        </div>
        <div class="card__row">
          <span class="card__label">时段</span>
          <span class="card__value">
            {{ formatDateTime(booking.startTime) }} — {{ formatDateTime(booking.endTime) }}
          </span>
        </div>
        <div class="card__row">
          <span class="card__label">套餐</span>
          <span class="card__value">
            {{ booking.setMealName }}（{{ formatDuration(booking.durationMinutes) }}）
          </span>
        </div>
        <div class="card__row">
          <span class="card__label">金额</span>
          <span class="card__value card__value--amount">
            {{ formatAmount(booking.packagePrice) }}
          </span>
        </div>
        <div class="card__row">
          <span class="card__label">预约号</span>
          <span class="card__value">{{ booking.bookingNo }}</span>
        </div>
        <div
          v-if="booking.orderNo"
          class="card__row"
        >
          <span class="card__label">订单号</span>
          <span class="card__value">{{ booking.orderNo }}</span>
        </div>
        <div class="card__row">
          <span class="card__label">创建时间</span>
          <span class="card__value">{{ formatDateTime(booking.createdAt) }}</span>
        </div>
      </section>

      <div
        v-if="canCancel"
        class="actions"
      >
        <van-button
          block
          plain
          type="danger"
          @click="onCancel"
        >
          取消预约
        </van-button>
      </div>
    </PageState>
  </div>
</template>

<style scoped>
.detail {
  padding-bottom: 24px;
}

.card {
  margin: 12px;
  padding: 6px 14px;
}

.card__row {
  display: flex;
  gap: 12px;
  padding: 10px 0;
  font-size: 13px;
}

.card__row + .card__row {
  border-top: 1px solid var(--ktv-color-border);
}

.card__label {
  flex: 0 0 72px;
  color: var(--ktv-color-text-weak);
}

.card__value {
  flex: 1 1 0;
  min-width: 0;
  text-align: right;
  word-break: break-all;
}

.card__value--amount {
  color: var(--price-orange);
  font-weight: 700;
}

.actions {
  padding: 4px 12px 12px;
}
</style>
