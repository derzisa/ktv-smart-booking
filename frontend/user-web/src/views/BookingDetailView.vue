<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import dayjs from 'dayjs'
import PageState from '@/components/PageState.vue'
import { cancelBooking, getMyBooking } from '@/api/booking'
import { getErrorMessage } from '@/utils/request'
import { formatAmount, formatDateTime, formatDuration } from '@/utils/format'
import type { BookingStatus, BookingVO } from '@/types/booking'

/** 预约详情（GET /api/bookings/{id}；仅 PENDING_PAYMENT / CONFIRMED 可取消） */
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

const STATUS_SUB: Record<BookingStatus, string> = {
  PENDING_PAYMENT: '请在支付倒计时内完成支付，超时预约将自动关闭',
  CONFIRMED: '请按时到店，向前台报订单号即可',
  IN_USE: '正在使用中，祝唱得尽兴',
  COMPLETED: '本次欢唱已结束，欢迎下次再来',
  CANCELLED: '预约已取消，时段已释放',
  EXPIRED: '超时未支付，预约已自动关闭',
}

const canCancel = computed(
  () =>
    booking.value?.bookingStatus === 'PENDING_PAYMENT' ||
    booking.value?.bookingStatus === 'CONFIRMED',
)

function hm(iso: string): string {
  return dayjs(iso).format('HH:mm')
}

function md(iso: string): string {
  return dayjs(iso).format('M/D')
}

function crossDay(start: string, end: string): boolean {
  return dayjs(start).format('YYYY-MM-DD') !== dayjs(end).format('YYYY-MM-DD')
}

const timeRangeText = computed(() => {
  const b = booking.value
  if (!b) return ''
  return `${formatDateTime(b.startTime)}–${crossDay(b.startTime, b.endTime) ? '次日 ' : ''}${hm(b.endTime)}`
})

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
  <div class="ktv-page od-page">
    <header class="k-topbar">
      <button
        type="button"
        class="k-iconbtn"
        aria-label="返回"
        @click="router.back()"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <span class="k-topbar__title">预约详情</span>
      <span class="k-spacer" />
    </header>

    <PageState
      :loading="loading"
      :error="errorMessage"
      @retry="load"
    >
      <template v-if="booking">
        <section class="od-hero">
          <div class="od-hero__eq" aria-hidden="true"><i /><i /><i /><i /></div>
          <div class="od-hero__status">{{ STATUS_TEXT[booking.bookingStatus] }}</div>
          <div class="od-hero__sub">{{ STATUS_SUB[booking.bookingStatus] }}</div>
          <div class="od-hero__store">{{ booking.storeName }}</div>
          <div class="od-hero__room">{{ booking.roomName }} · {{ booking.roomTypeName }} · {{ booking.setMealName }}</div>
          <div class="od-hero__time">
            <b>{{ hm(booking.startTime) }}</b>
            <span>{{ md(booking.startTime) }}</span>
            <i />
            <b>{{ hm(booking.endTime) }}</b>
            <span>{{ crossDay(booking.startTime, booking.endTime) ? '次日' : '同日' }}</span>
          </div>
        </section>

        <section class="k-card info-card">
          <div class="info-row"><span>状态</span><b>{{ STATUS_TEXT[booking.bookingStatus] }}</b></div>
          <div class="info-row"><span>门店</span><b>{{ booking.storeName }}</b></div>
          <div class="info-row"><span>包厢</span><b>{{ booking.roomName }}（{{ booking.roomTypeName }}）</b></div>
          <div class="info-row info-row--time"><span>时段</span><b class="num time-pair">{{ timeRangeText }}</b></div>
          <div class="info-row"><span>套餐</span><b>{{ booking.setMealName }}（{{ formatDuration(booking.durationMinutes) }}）</b></div>
          <div class="info-row"><span>金额</span><b class="accent">{{ formatAmount(booking.packagePrice) }}</b></div>
          <div
            v-if="booking.orderNo"
            class="info-row"
          >
            <span>订单号</span><b class="num">{{ booking.orderNo }}</b>
          </div>
          <div class="info-row"><span>创建时间</span><b class="num">{{ formatDateTime(booking.createdAt) }}</b></div>
        </section>

        <div
          v-if="canCancel"
          class="od-actions"
        >
          <button
            type="button"
            class="k-btn k-btn--danger-ghost"
            @click="onCancel"
          >
            取消预约
          </button>
        </div>
      </template>
    </PageState>
  </div>
</template>

<style scoped>
.od-page {
  padding-bottom: 32px;
}

.od-page :deep(.page-state > .err-panel),
.od-page :deep(.page-state > .skel-card) {
  margin: 12px 16px;
}

.od-hero {
  margin: 4px 16px 0;
  padding: 20px 18px 18px;
  background: var(--ink);
  color: #fff;
  border-radius: 22px;
  position: relative;
  overflow: hidden;
}

.od-hero__status {
  font-size: 24px;
  font-weight: 800;
  letter-spacing: 0.5px;
  line-height: 1.25;
  color: #fff;
}

.od-hero__sub {
  margin-top: 4px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.76);
}

.od-hero__store {
  margin-top: 18px;
  font-size: 15px;
  font-weight: 700;
}

.od-hero__room {
  margin-top: 2px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.76);
}

.od-hero__time {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px dashed rgba(255, 255, 255, 0.22);
}

.od-hero__time b {
  font-family: var(--num);
  font-size: 22px;
  font-weight: 700;
}

.od-hero__time span {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.76);
}

.od-hero__time i {
  flex: 1;
  height: 1px;
  background: rgba(255, 255, 255, 0.22);
  position: relative;
  min-width: 16px;
}

.od-hero__time i::after {
  content: '';
  position: absolute;
  right: 0;
  top: -3px;
  border-left: 5px solid rgba(255, 255, 255, 0.32);
  border-top: 3.5px solid transparent;
  border-bottom: 3.5px solid transparent;
}

.od-hero__eq {
  position: absolute;
  right: 14px;
  top: 18px;
  display: flex;
  gap: 4px;
  align-items: flex-end;
  height: 44px;
  opacity: 0.85;
}

.od-hero__eq i {
  width: 5px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.14);
}

.od-hero__eq i:nth-child(1) { height: 16px; }
.od-hero__eq i:nth-child(2) { height: 34px; background: var(--primary); }
.od-hero__eq i:nth-child(3) { height: 24px; }
.od-hero__eq i:nth-child(4) { height: 42px; background: var(--accent); }

.info-card {
  margin: 12px 16px 0;
  padding: 4px 16px;
}

.info-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  padding: 13px 0;
  font-size: 14px;
}

.info-row + .info-row {
  border-top: 1px solid var(--line);
}

.info-row span {
  flex: 0 0 70px;
  color: var(--t3);
}

.info-row b {
  flex: 1;
  text-align: right;
  font-weight: 600;
  color: var(--t1);
  word-break: break-all;
}

.info-row b.num {
  font-family: var(--num);
  letter-spacing: 0.2px;
}

.info-row--time span {
  flex: 0 0 48px;
}

.info-row b.time-pair {
  font-size: 12px;
  letter-spacing: 0;
  white-space: nowrap;
  word-break: normal;
}

.info-row b.accent {
  color: var(--accent-ink);
  font-family: var(--num);
  font-size: 15px;
}

.od-actions {
  display: flex;
  gap: 10px;
  margin: 16px 16px 0;
}

.od-actions .k-btn {
  flex: 1;
}
</style>
